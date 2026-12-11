-- "A friend is on" becomes a notice for every friend who opens the game, with one brake: the same
-- friend does not trigger another one for the same player for a while. And the player can turn the
-- whole thing off from inside the game - the switch is stored on the account, so it follows him to
-- any phone, and the sender checks it before it speaks.
alter table public.imp_push_settings
  add column if not exists friend_online_gap interval not null default interval '30 minutes';

alter table public.imp_profiles
  add column if not exists friend_online_on boolean not null default true;

create table if not exists public.imp_friend_online_sent (
  player_id uuid not null references auth.users(id) on delete cascade,
  friend_id uuid not null references auth.users(id) on delete cascade,
  sent_at timestamptz not null default now(),
  primary key (player_id, friend_id)
);
alter table public.imp_friend_online_sent enable row level security;

-- The switch, read and written by the player's own token only.
create or replace function public.imp_push_prefs() returns jsonb
language plpgsql security definer set search_path to 'public' as $f$
declare v_uid uuid := auth.uid(); v_on boolean;
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  select friend_online_on into v_on from public.imp_profiles where id = v_uid;
  return jsonb_build_object('friend_online', coalesce(v_on, true));
end $f$;

create or replace function public.imp_push_prefs_set(p_friend_online boolean) returns jsonb
language plpgsql security definer set search_path to 'public' as $f$
declare v_uid uuid := auth.uid();
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  update public.imp_profiles set friend_online_on = coalesce(p_friend_online, true) where id = v_uid;
  return jsonb_build_object('friend_online', coalesce(p_friend_online, true));
end $f$;

revoke all on function public.imp_push_prefs() from public, anon;
revoke all on function public.imp_push_prefs_set(boolean) from public, anon;
grant execute on function public.imp_push_prefs() to authenticated;
grant execute on function public.imp_push_prefs_set(boolean) to authenticated;

create or replace function public.imp_notify_friend_online() returns int
language plpgsql security definer set search_path to 'public' as $f$
declare
  v_count int := 0;
  r record;
  v_names text[];
  v_body text;
  v_win interval;
  v_gap interval;
begin
  if not public.imp_awake() then return 0; end if;
  select friend_online_window, friend_online_gap into v_win, v_gap
    from public.imp_push_settings where id = 1;
  v_win := coalesce(v_win, interval '3 minutes');
  v_gap := coalesce(v_gap, interval '30 minutes');

  for r in
    select t.user_id
      from (select distinct user_id from public.imp_push_tokens) t
      join public.imp_profiles pr on pr.id = t.user_id and pr.friend_online_on
      left join public.imp_presence p on p.user_id = t.user_id
     where coalesce(p.last_seen, 'epoch'::timestamptz) < now() - v_win
       and exists (select 1 from public.imp_friends f
                     join public.imp_presence fp on fp.user_id = f.friend_id
                    where f.owner_id = t.user_id
                      and fp.last_seen > now() - v_win
                      and not exists (select 1 from public.imp_friend_online_sent s
                                       where s.player_id = t.user_id
                                         and s.friend_id = f.friend_id
                                         and s.sent_at > now() - v_gap))
  loop
    select array_agg(pr.display_name order by pr.display_name) into v_names
      from public.imp_friends f
      join public.imp_presence fp on fp.user_id = f.friend_id
      join public.imp_profiles pr on pr.id = f.friend_id
     where f.owner_id = r.user_id
       and fp.last_seen > now() - v_win
       and not exists (select 1 from public.imp_friend_online_sent s
                        where s.player_id = r.user_id
                          and s.friend_id = f.friend_id
                          and s.sent_at > now() - v_gap);
    if v_names is null or coalesce(array_length(v_names, 1), 0) = 0 then continue; end if;
    v_body := case when array_length(v_names, 1) = 1
      then 'صاحبك ' || v_names[1] || ' فاتح دلوقتي لو عايز تلعب معاه'
      else 'عندك أكتر من صاحب فاتح، ادخل العب معاهم' end;
    perform public.imp_push_notify(r.user_id, 'friend_online', 'صحابك بيلعبوا', v_body);
    insert into public.imp_friend_online_sent(player_id, friend_id, sent_at)
      select r.user_id, f.friend_id, now()
        from public.imp_friends f
        join public.imp_presence fp on fp.user_id = f.friend_id
       where f.owner_id = r.user_id
         and fp.last_seen > now() - v_win
         and not exists (select 1 from public.imp_friend_online_sent s
                          where s.player_id = r.user_id
                            and s.friend_id = f.friend_id
                            and s.sent_at > now() - v_gap)
      on conflict (player_id, friend_id) do update set sent_at = now();
    v_count := v_count + 1;
  end loop;
  return v_count;
end $f$;

revoke all on function public.imp_notify_friend_online() from public, anon, authenticated;
