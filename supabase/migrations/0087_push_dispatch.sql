-- The sender: Postgres itself mints a Google token from the service account kept in the vault and
-- hands every queued notice to Firebase Cloud Messaging. Nothing here holds a secret in a file or
-- a commit; the only copy of the key is vault.decrypted_secrets('fcm_service_account').
create extension if not exists pg_net;

create table if not exists public.imp_push_oauth (
  id int primary key,
  access_token text,
  expires_at timestamptz,
  request_id bigint,
  updated_at timestamptz not null default now(),
  constraint imp_push_oauth_single check (id = 1)
);
alter table public.imp_push_oauth enable row level security;

-- One row per attempt, so a failure can be seen instead of guessed.
create table if not exists public.imp_push_log (
  id bigserial primary key,
  outbox_id bigint,
  token text,
  request_id bigint,
  status int,
  error text,
  created_at timestamptz not null default now()
);
alter table public.imp_push_log enable row level security;

-- base64url without padding, the shape a JWT needs.
create or replace function public.imp_push_b64(p_bytes bytea) returns text
language sql immutable as $f$
  select replace(replace(rtrim(encode(p_bytes, 'base64'), '='), '+', '-'), '/', '_');
$f$;

-- The signed assertion Google exchanges for an access token.
create or replace function public.imp_push_jwt() returns text
language plpgsql security definer set search_path to 'public' as $f$
declare
  v_sa jsonb;
  v_key text;
  v_iat bigint := extract(epoch from now())::bigint;
  v_header text;
  v_claims text;
  v_input text;
  v_sig bytea;
begin
  select decrypted_secret::jsonb into v_sa
    from vault.decrypted_secrets where name = 'fcm_service_account';
  if v_sa is null then raise exception 'no_fcm_key'; end if;
  v_key := v_sa->>'private_key';
  v_header := public.imp_push_b64(convert_to(jsonb_build_object('alg','RS256','typ','JWT')::text, 'utf8'));
  v_claims := public.imp_push_b64(convert_to(jsonb_build_object(
      'iss', v_sa->>'client_email',
      'scope', 'https://www.googleapis.com/auth/firebase.messaging',
      'aud', 'https://oauth2.googleapis.com/token',
      'iat', v_iat,
      'exp', v_iat + 3600)::text, 'utf8'));
  v_input := v_header || '.' || v_claims;
  v_sig := extensions.sign(convert_to(v_input, 'utf8'), convert_to(v_key, 'utf8'), 'sha256');
  return v_input || '.' || public.imp_push_b64(v_sig);
end $f$;

-- A live access token, cached until shortly before it expires. Returns null while a fresh one is
-- still being fetched; the next run picks it up.
create or replace function public.imp_push_access_token() returns text
language plpgsql security definer set search_path to 'public' as $f$
declare r public.imp_push_oauth; v_tok text; v_secs int; v_req bigint;
begin
  select * into r from public.imp_push_oauth where id = 1;
  if r.access_token is not null and r.expires_at > now() + interval '5 minutes' then
    return r.access_token;
  end if;
  if r.request_id is not null then
    -- the answer may already be here
    select h.content::jsonb->>'access_token', coalesce((h.content::jsonb->>'expires_in')::int, 3600)
      into v_tok, v_secs
      from net._http_response h where h.id = r.request_id and h.status_code = 200;
    if v_tok is not null then
      update public.imp_push_oauth
        set access_token = v_tok, expires_at = now() + make_interval(secs => v_secs),
            request_id = null, updated_at = now()
        where id = 1;
      return v_tok;
    end if;
  end if;
  v_req := net.http_post(
    url := 'https://oauth2.googleapis.com/token',
    body := jsonb_build_object('grant_type', 'urn:ietf:params:oauth:grant-type:jwt-bearer',
                               'assertion', public.imp_push_jwt()),
    headers := jsonb_build_object('Content-Type', 'application/json'));
  insert into public.imp_push_oauth(id, request_id, updated_at)
    values (1, v_req, now())
    on conflict (id) do update set request_id = v_req, updated_at = now();
  return null;
end $f$;

-- Hands every waiting notice to Firebase, one request per phone. Returns how many were sent.
create or replace function public.imp_push_drain() returns int
language plpgsql security definer set search_path to 'public' as $f$
declare
  v_tok text := public.imp_push_access_token();
  v_count int := 0;
  v_req bigint;
  r record;
begin
  if v_tok is null then return 0; end if;
  for r in
    select o.id, o.kind, o.title, o.body, o.data, t.token
      from public.imp_push_outbox o
      join public.imp_push_tokens t on t.user_id = o.user_id
     where o.sent_at is null
     order by o.id
     limit 200
  loop
    v_req := net.http_post(
      url := 'https://fcm.googleapis.com/v1/projects/impostergamezian/messages:send',
      body := jsonb_build_object('message', jsonb_build_object(
                'token', r.token,
                'notification', jsonb_build_object(
                    'title', coalesce(r.title, 'Imposter'),
                    'body', r.body),
                'data', coalesce(r.data, '{}'::jsonb) || jsonb_build_object('kind', r.kind),
                'android', jsonb_build_object('priority', 'high'))),
      headers := jsonb_build_object('Content-Type', 'application/json',
                                    'Authorization', 'Bearer ' || v_tok));
    insert into public.imp_push_log(outbox_id, token, request_id) values (r.id, r.token, v_req);
    v_count := v_count + 1;
  end loop;
  -- a notice is done once it has gone to every phone that belongs to that player, and a player
  -- with no phone registered is closed out instead of waiting for ever
  update public.imp_push_outbox o set sent_at = now(), error = 'no_device'
   where o.sent_at is null
     and not exists (select 1 from public.imp_push_tokens t where t.user_id = o.user_id);
  update public.imp_push_outbox o set sent_at = now()
   where o.sent_at is null
     and not exists (select 1 from public.imp_push_tokens t
                      where t.user_id = o.user_id
                        and not exists (select 1 from public.imp_push_log l
                                         where l.outbox_id = o.id and l.token = t.token));
  return v_count;
end $f$;

-- Reads back what Google said, so a refused token is recorded instead of looking sent.
create or replace function public.imp_push_check() returns int
language plpgsql security definer set search_path to 'public' as $f$
declare v_count int := 0; r record;
begin
  for r in
    select l.id, l.request_id, h.status_code, h.content
      from public.imp_push_log l
      join net._http_response h on h.id = l.request_id
     where l.status is null
  loop
    update public.imp_push_log
       set status = r.status_code,
           error = case when r.status_code = 200 then null else left(r.content, 300) end
     where id = r.id;
    -- a token Google no longer knows is dead weight
    if r.status_code = 404 then
      delete from public.imp_push_tokens where token = (select token from public.imp_push_log where id = r.id);
    end if;
    v_count := v_count + 1;
  end loop;
  return v_count;
end $f$;

revoke all on function public.imp_push_jwt() from public, anon, authenticated;
revoke all on function public.imp_push_access_token() from public, anon, authenticated;
revoke all on function public.imp_push_drain() from public, anon, authenticated;
revoke all on function public.imp_push_check() from public, anon, authenticated;

-- every minute: send what is waiting, then read what came back
select cron.schedule('imp_push_drain', '* * * * *', $c$select public.imp_push_drain()$c$);
select cron.schedule('imp_push_check', '* * * * *', $c$select public.imp_push_check()$c$);
