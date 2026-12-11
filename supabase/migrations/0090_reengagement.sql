-- Notices that bring a player back: one every two hours during the day, and one when a friend is
-- in the game while he is not. Both go through the same outbox as gifts and invites, so the sender
-- stays the single place that talks to Google.
--
-- Presence is new: the game pings while it is in front, and "online" means a ping in the last three
-- minutes. Everything here is quiet between 23:00 and 10:00 Cairo time, and every notice is capped
-- so a player never gets spammed.
create table if not exists public.imp_presence (
  user_id uuid primary key references auth.users(id) on delete cascade,
  last_seen timestamptz not null default now()
);
alter table public.imp_presence enable row level security;

create or replace function public.imp_ping() returns void
language plpgsql security definer set search_path to 'public' as $f$
declare v_uid uuid := auth.uid();
begin
  if v_uid is null then return; end if;
  insert into public.imp_presence(user_id, last_seen) values (v_uid, now())
  on conflict (user_id) do update set last_seen = now();
end $f$;

revoke all on function public.imp_ping() from public, anon;
grant execute on function public.imp_ping() to authenticated;

-- True between 10:00 and 23:00 in Cairo, the only hours anything here speaks.
create or replace function public.imp_awake() returns boolean
language sql stable as $f$
  select (now() at time zone 'Africa/Cairo')::time >= time '10:00'
     and (now() at time zone 'Africa/Cairo')::time < time '23:00';
$f$;

-- "Come and play": at most one every two hours, only for a player who is not in the game now and
-- was not playing in the last half hour.
create or replace function public.imp_notify_comeback() returns int
language plpgsql security definer set search_path to 'public' as $f$
declare v_count int := 0; r record;
begin
  delete from public.imp_push_outbox where created_at < now() - interval '7 days';
  if not public.imp_awake() then return 0; end if;
  for r in
    select t.user_id
      from (select distinct user_id from public.imp_push_tokens) t
      left join public.imp_presence p on p.user_id = t.user_id
     where coalesce(p.last_seen, 'epoch'::timestamptz) < now() - interval '30 minutes'
       and not exists (select 1 from public.imp_players pl
                        where pl.user_id = t.user_id and pl.is_active
                          and pl.last_seen > now() - interval '30 minutes')
       and not exists (select 1 from public.imp_push_outbox o
                        where o.user_id = t.user_id and o.kind = 'comeback'
                          and o.created_at > now() - interval '2 hours')
  loop
    perform public.imp_push_notify(r.user_id, 'comeback', 'وحشتنا',
                                   'ادخل العب واتحدى صحابك دلوقتي');
    v_count := v_count + 1;
  end loop;
  return v_count;
end $f$;

-- "A friend is on": only when he is away and a friend is in the game right now, at most twice a day.
create or replace function public.imp_notify_friend_online() returns int
language plpgsql security definer set search_path to 'public' as $f$
declare
  v_count int := 0;
  r record;
  v_names text[];
  v_body text;
  v_day timestamptz;
begin
  if not public.imp_awake() then return 0; end if;
  v_day := date_trunc('day', now() at time zone 'Africa/Cairo') at time zone 'Africa/Cairo';
  for r in
    select t.user_id
      from (select distinct user_id from public.imp_push_tokens) t
      left join public.imp_presence p on p.user_id = t.user_id
     where coalesce(p.last_seen, 'epoch'::timestamptz) < now() - interval '3 minutes'
       and exists (select 1 from public.imp_friends f
                     join public.imp_presence fp on fp.user_id = f.friend_id
                    where f.owner_id = t.user_id
                      and fp.last_seen > now() - interval '3 minutes')
       and (select count(*) from public.imp_push_outbox o
             where o.user_id = t.user_id and o.kind = 'friend_online'
               and o.created_at >= v_day) < 2
  loop
    select array_agg(pr.display_name order by pr.display_name) into v_names
      from public.imp_friends f
      join public.imp_presence fp on fp.user_id = f.friend_id
      join public.imp_profiles pr on pr.id = f.friend_id
     where f.owner_id = r.user_id
       and fp.last_seen > now() - interval '3 minutes';
    if v_names is null or coalesce(array_length(v_names, 1), 0) = 0 then continue; end if;
    v_body := case when array_length(v_names, 1) = 1
      then 'صاحبك ' || v_names[1] || ' فاتح دلوقتي لو عايز تلعب معاه'
      else 'عندك أكتر من صاحب فاتح، ادخل العب معاهم' end;
    perform public.imp_push_notify(r.user_id, 'friend_online', 'صحابك بيلعبوا', v_body);
    v_count := v_count + 1;
  end loop;
  return v_count;
end $f$;

revoke all on function public.imp_notify_comeback() from public, anon, authenticated;
revoke all on function public.imp_notify_friend_online() from public, anon, authenticated;

select cron.schedule('imp_notify_comeback', '*/15 * * * *', $c$select public.imp_notify_comeback()$c$);
select cron.schedule('imp_notify_friend_online', '*/10 * * * *', $c$select public.imp_notify_friend_online()$c$);
