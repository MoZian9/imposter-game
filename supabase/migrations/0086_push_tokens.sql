-- Push: where the server can reach a phone, and the notices it still owes. A token is the address
-- of one install: it belongs to whoever registered it last, so a reinstall or a second phone
-- replaces the row instead of piling up. Nothing reads these tables from a client; the app writes
-- through one function and the sender uses the service role.
create table if not exists public.imp_push_tokens (
  token text primary key,
  user_id uuid not null references auth.users(id) on delete cascade,
  platform text not null default 'android',
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);
create index if not exists imp_push_tokens_user_idx on public.imp_push_tokens(user_id);
alter table public.imp_push_tokens enable row level security;

create table if not exists public.imp_push_outbox (
  id bigserial primary key,
  user_id uuid not null references auth.users(id) on delete cascade,
  kind text not null default 'news',
  title text,
  body text not null,
  data jsonb not null default '{}'::jsonb,
  created_at timestamptz not null default now(),
  sent_at timestamptz,
  error text
);
create index if not exists imp_push_outbox_pending_idx
  on public.imp_push_outbox(created_at) where sent_at is null;
alter table public.imp_push_outbox enable row level security;

-- The phone registers the token it got from Firebase, with the player who is signed in now.
create or replace function public.imp_push_register(p_token text, p_platform text default 'android')
returns jsonb language plpgsql security definer set search_path to 'public' as $f$
declare v_uid uuid := auth.uid(); v_token text := btrim(coalesce(p_token, ''));
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  if v_token = '' then raise exception 'no_token'; end if;
  insert into public.imp_push_tokens(token, user_id, platform, updated_at)
  values (v_token, v_uid, coalesce(nullif(btrim(p_platform), ''), 'android'), now())
  on conflict (token) do update
    set user_id = excluded.user_id, platform = excluded.platform, updated_at = now();
  return jsonb_build_object('ok', true);
end $f$;

-- Signing out on this phone stops the notices for it.
create or replace function public.imp_push_forget(p_token text)
returns jsonb language plpgsql security definer set search_path to 'public' as $f$
declare v_uid uuid := auth.uid(); v_token text := btrim(coalesce(p_token, ''));
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  delete from public.imp_push_tokens where token = v_token and user_id = v_uid;
  return jsonb_build_object('ok', true);
end $f$;

revoke all on function public.imp_push_register(text, text) from public, anon;
revoke all on function public.imp_push_forget(text) from public, anon;
grant execute on function public.imp_push_register(text, text) to authenticated;
grant execute on function public.imp_push_forget(text) to authenticated;

-- One door for anything in the game that has something to say to a phone: it leaves a row here and
-- the sender picks it up. Only server code calls this, never a client.
create or replace function public.imp_push_notify(
  p_user uuid, p_kind text, p_title text, p_body text, p_data jsonb default '{}'::jsonb
) returns bigint language plpgsql security definer set search_path to 'public' as $f$
declare v_id bigint;
begin
  if p_user is null then return null; end if;
  if coalesce(btrim(p_body), '') = '' then return null; end if;
  insert into public.imp_push_outbox(user_id, kind, title, body, data)
  values (p_user, coalesce(nullif(btrim(p_kind), ''), 'news'), nullif(btrim(p_title), ''), p_body,
          coalesce(p_data, '{}'::jsonb))
  returning id into v_id;
  return v_id;
end $f$;

revoke all on function public.imp_push_notify(uuid, text, text, text, jsonb) from public, anon, authenticated;
