-- One row holds every number the re-engagement notices use, so changing one of them is an UPDATE
-- and not a deploy. The hours are Cairo wall-clock: nothing of the "come and play" kind goes out
-- between midnight and noon, which is what he asked for; a half-open window [from, to) means
-- 12:00 up to 24:00 covers the whole afternoon and evening.
create table if not exists public.imp_push_settings (
  id int primary key,
  quiet_from time not null,
  quiet_to time not null,
  comeback_gap interval not null,
  friend_online_per_day int not null,
  friend_online_window interval not null,
  constraint imp_push_settings_single check (id = 1)
);
alter table public.imp_push_settings enable row level security;

insert into public.imp_push_settings(id, quiet_from, quiet_to, comeback_gap, friend_online_per_day, friend_online_window)
values (1, time '12:00', time '24:00', interval '2 hours', 2, interval '3 minutes')
on conflict (id) do nothing;

create or replace function public.imp_awake() returns boolean
language sql stable security definer set search_path to 'public' as $f$
  select exists (
    select 1 from public.imp_push_settings s
     where (now() at time zone 'Africa/Cairo')::time >= s.quiet_from
       and (now() at time zone 'Africa/Cairo')::time < s.quiet_to
  );
$f$;

create or replace function public.imp_notify_comeback() returns int
language plpgsql security definer set search_path to 'public' as $f$
declare v_count int := 0; r record; v_gap interval; v_win interval;
begin
  delete from public.imp_push_outbox where created_at < now() - interval '7 days';
  if not public.imp_awake() then return 0; end if;
  select comeback_gap, friend_online_window into v_gap, v_win from public.imp_push_settings where id = 1;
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
                          and o.created_at > now() - coalesce(v_gap, interval '2 hours'))
  loop
    perform public.imp_push_notify(r.user_id, 'comeback', 'وحشتنا',
                                   'ادخل العب واتحدى صحابك دلوقتي');
    v_count := v_count + 1;
  end loop;
  return v_count;
end $f$;

create or replace function public.imp_notify_friend_online() returns int
language plpgsql security definer set search_path to 'public' as $f$
declare
  v_count int := 0;
  r record;
  v_names text[];
  v_body text;
  v_day timestamptz;
  v_max int;
  v_win interval;
begin
  if not public.imp_awake() then return 0; end if;
  select friend_online_per_day, friend_online_window into v_max, v_win
    from public.imp_push_settings where id = 1;
  v_max := coalesce(v_max, 2);
  v_win := coalesce(v_win, interval '3 minutes');
  v_day := date_trunc('day', now() at time zone 'Africa/Cairo') at time zone 'Africa/Cairo';
  for r in
    select t.user_id
      from (select distinct user_id from public.imp_push_tokens) t
      left join public.imp_presence p on p.user_id = t.user_id
     where coalesce(p.last_seen, 'epoch'::timestamptz) < now() - v_win
       and exists (select 1 from public.imp_friends f
                     join public.imp_presence fp on fp.user_id = f.friend_id
                    where f.owner_id = t.user_id
                      and fp.last_seen > now() - v_win)
       and (select count(*) from public.imp_push_outbox o
             where o.user_id = t.user_id and o.kind = 'friend_online'
               and o.created_at >= v_day) < v_max
  loop
    select array_agg(pr.display_name order by pr.display_name) into v_names
      from public.imp_friends f
      join public.imp_presence fp on fp.user_id = f.friend_id
      join public.imp_profiles pr on pr.id = f.friend_id
     where f.owner_id = r.user_id
       and fp.last_seen > now() - v_win;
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
