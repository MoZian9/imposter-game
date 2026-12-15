-- A notice on the owner's phone the moment a player first enters the game.
--
-- "New user" means a row appears in imp_profiles, which happens the first time a verified account
-- sets a name (the app calls imp_profile_upsert right after the code is confirmed). Raw auth
-- signups are not counted: those include people who never confirm and never get in.
--
-- Nothing is read from auth.users, nothing carries an email, a password or a token. The notice is
-- a name and the time.
--
-- The check is a watermark, not a webhook: a webhook fires once and Supabase does not retry it, so
-- a receiver that is down loses that signup for ever. Here the watermark only moves forward after
-- the notices are written, so a missed run is caught up by the next one.

create table if not exists public.imp_new_user_watch (
  id int primary key default 1 check (id = 1),
  target_id uuid references auth.users(id) on delete set null,
  last_seen timestamptz not null default now(),
  last_run timestamptz,
  last_found int not null default 0
);
alter table public.imp_new_user_watch enable row level security;

-- who hears about it: the owner's account, and only his. Written once, never by the app.
insert into public.imp_new_user_watch (id, target_id, last_seen)
values (1, 'd295845e-e71e-4f0d-8d4f-846b4637a155', now())
on conflict (id) do nothing;

-- Every player the check has ever reported, whether the phone took the notice or not. This is the
-- fallback: a notice the phone never received still leaves a row here to be read later.
create table if not exists public.imp_new_user_log (
  id bigserial primary key,
  profile_id uuid not null,
  display_name text not null,
  joined_at timestamptz not null,
  noticed_at timestamptz not null default now(),
  outbox_id bigint,
  error text
);
create unique index if not exists imp_new_user_log_profile_key
  on public.imp_new_user_log (profile_id);
alter table public.imp_new_user_log enable row level security;

create index if not exists imp_profiles_joined_idx on public.imp_profiles (created_at);

-- Writes one notice per player who has entered since the last run, and moves the watermark.
-- Returns how many players it reported.
create or replace function public.imp_new_user_notice() returns int
language plpgsql security definer set search_path to 'public' as $f$
declare
  v_last timestamptz;
  v_target uuid;
  v_max timestamptz;
  v_n int := 0;
  v_out bigint;
  r record;
begin
  select w.last_seen, w.target_id into v_last, v_target
    from public.imp_new_user_watch w where w.id = 1;
  if v_target is null then
    update public.imp_new_user_watch set last_run = now(), last_found = 0 where id = 1;
    return 0;
  end if;
  -- No live token on the owner's phone: hold the watermark where it is instead of reporting a
  -- player nobody will hear about. The next run picks the backlog up once the app registers again,
  -- and the body still carries the real join time.
  if not exists (select 1 from public.imp_push_tokens t where t.user_id = v_target) then
    update public.imp_new_user_watch set last_run = now(), last_found = 0 where id = 1;
    return 0;
  end if;
  if v_last is null then v_last := now(); end if;
  for r in
    select p.id, p.display_name, p.created_at
      from public.imp_profiles p
     where p.created_at > v_last
     order by p.created_at
     limit 50
  loop
    -- a player is reported once, even if the watermark is ever put back
    if exists (select 1 from public.imp_new_user_log l where l.profile_id = r.id) then
      v_max := greatest(coalesce(v_max, r.created_at), r.created_at);
      continue;
    end if;
    insert into public.imp_push_outbox (user_id, kind, title, body, data)
    values (v_target, 'new_user', 'لاعب جديد',
            r.display_name || ' دخل اللعبة ' ||
              to_char(r.created_at at time zone 'Africa/Cairo', 'HH24:MI'),
            jsonb_build_object('kind', 'new_user', 'profile_id', r.id))
    returning id into v_out;
    insert into public.imp_new_user_log (profile_id, display_name, joined_at, outbox_id)
    values (r.id, r.display_name, r.created_at, v_out);
    v_max := greatest(coalesce(v_max, r.created_at), r.created_at);
    v_n := v_n + 1;
  end loop;
  update public.imp_new_user_watch
     set last_seen = coalesce(v_max, last_seen), last_run = now(), last_found = v_n
   where id = 1;
  -- a notice the phone never took leaves its reason in the log, so the fallback is readable
  update public.imp_new_user_log l
     set error = o.error
    from public.imp_push_outbox o
   where o.id = l.outbox_id
     and l.error is null
     and o.sent_at is not null
     and o.error is not null;
  return v_n;
end $f$;

revoke all on function public.imp_new_user_notice() from public, anon, authenticated;

-- every five minutes; the drain that actually sends to the phone already runs every minute
select cron.schedule('imp_new_user_notice', '*/5 * * * *', $c$select public.imp_new_user_notice()$c$);
