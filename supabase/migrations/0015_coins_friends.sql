-- 0015_coins_friends.sql
-- Coins, the daily grant, friends, sending coins, remove and block.
-- Everything here is server-side: the app can read a balance, it can never write one.

-- ---------------------------------------------------------------------------
-- 1. Tables
-- ---------------------------------------------------------------------------

-- One row per direction, so "remove" can take someone off your own list only and
-- leave the other person's list alone.
create table if not exists public.imp_friends (
  owner_id  uuid not null references auth.users(id) on delete cascade,
  friend_id uuid not null references auth.users(id) on delete cascade,
  created_at timestamptz not null default now(),
  primary key (owner_id, friend_id),
  check (owner_id <> friend_id)
);

-- A block is stored once and read both ways: it is mutual in effect.
create table if not exists public.imp_blocks (
  blocker_id uuid not null references auth.users(id) on delete cascade,
  blocked_id uuid not null references auth.users(id) on delete cascade,
  created_at timestamptz not null default now(),
  primary key (blocker_id, blocked_id),
  check (blocker_id <> blocked_id)
);

-- Every coin send, so the 24 hour window is a fact on the server and not a timer in the app.
create table if not exists public.imp_coin_sends (
  id bigserial primary key,
  sender_id   uuid not null references auth.users(id) on delete cascade,
  receiver_id uuid not null references auth.users(id) on delete cascade,
  amount      int  not null default 20,
  sent_at     timestamptz not null default now()
);
create index if not exists imp_coin_sends_pair on public.imp_coin_sends (sender_id, receiver_id, sent_at desc);

-- The Cairo day the daily grant was last paid, so a player who was away still gets it once.
alter table public.imp_profiles add column if not exists daily_claimed_on date;

alter table public.imp_friends     enable row level security;
alter table public.imp_blocks      enable row level security;
alter table public.imp_coin_sends  enable row level security;
revoke all on public.imp_friends from anon, authenticated;
revoke all on public.imp_blocks from anon, authenticated;
revoke all on public.imp_coin_sends from anon, authenticated;

-- ---------------------------------------------------------------------------
-- 2. The two questions everything else asks
-- ---------------------------------------------------------------------------

create or replace function public.imp_is_blocked(a uuid, b uuid) returns boolean
language sql stable security definer set search_path to 'public' as $fn$
  select exists (select 1 from public.imp_blocks
                  where (blocker_id = a and blocked_id = b)
                     or (blocker_id = b and blocked_id = a));
$fn$;

-- +100 Coins per Cairo day, paid the first time the player is seen on a new day.
-- Cairo midnight, not UTC: the day is taken in Africa/Cairo, which carries Egypt's DST.
create or replace function public.imp_daily_claim() returns int
language plpgsql security definer set search_path to 'public' as $fn$
declare
  v_uid   uuid := auth.uid();
  v_today date := (now() at time zone 'Africa/Cairo')::date;
  v_bal   int;
begin
  if v_uid is null then return null; end if;
  insert into public.imp_profiles(id, display_name) values (v_uid, '') on conflict (id) do nothing;
  update public.imp_profiles
     set balance = balance + 100, daily_claimed_on = v_today
   where id = v_uid and (daily_claimed_on is null or daily_claimed_on < v_today);
  select balance into v_bal from public.imp_profiles where id = v_uid;
  return coalesce(v_bal, 100);
end $fn$;

-- ---------------------------------------------------------------------------
-- 3. Friends and coins
-- ---------------------------------------------------------------------------

create or replace function public.imp_friends_list() returns jsonb
language plpgsql security definer set search_path to 'public' as $fn$
declare v_uid uuid := auth.uid(); v_bal int; v_name text;
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  perform public.imp_daily_claim();
  select balance, display_name into v_bal, v_name from public.imp_profiles where id = v_uid;
  return jsonb_build_object(
    'me', jsonb_build_object('id', v_uid, 'name', coalesce(v_name, ''), 'balance', coalesce(v_bal, 100)),
    'send_amount', 20,
    'daily_amount', 100,
    'daily_available', (select coalesce(daily_claimed_on, date '2000-01-01') < (now() at time zone 'Africa/Cairo')::date
                          from public.imp_profiles where id = v_uid),
    'friends', coalesce((
      select jsonb_agg(jsonb_build_object(
        'id', f.friend_id,
        'name', coalesce(pr.display_name, 'لاعب'),
        'avatar', pr.avatar,
        'last_sent_at', ls.at,
        'can_send', (ls.at is null or ls.at < now() - interval '24 hours') and coalesce(v_bal, 0) >= 20
      ) order by coalesce(pr.display_name, ''))
      from public.imp_friends f
      left join public.imp_profiles pr on pr.id = f.friend_id
      left join lateral (select max(s.sent_at) as at from public.imp_coin_sends s
                          where s.sender_id = v_uid and s.receiver_id = f.friend_id) ls on true
      where f.owner_id = v_uid
        and not public.imp_is_blocked(v_uid, f.friend_id)), '[]'::jsonb),
    'blocked', coalesce((
      select jsonb_agg(jsonb_build_object(
        'id', b.blocked_id,
        'name', coalesce((select display_name from public.imp_profiles where id = b.blocked_id), 'لاعب'))
        order by b.created_at desc)
      from public.imp_blocks b where b.blocker_id = v_uid), '[]'::jsonb)
  );
end $fn$;

-- Added by the name the player already has on their profile, which is unique.
create or replace function public.imp_friend_add(p_name text) returns jsonb
language plpgsql security definer set search_path to 'public' as $fn$
declare v_uid uuid := auth.uid(); v_name text := trim(coalesce(p_name, '')); v_target uuid;
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  if length(v_name) < 2 then raise exception 'bad_name'; end if;
  select id into v_target from public.imp_profiles where lower(display_name) = lower(v_name) limit 1;
  if v_target is null then raise exception 'no_such_player'; end if;
  if v_target = v_uid then raise exception 'self_friend'; end if;
  if public.imp_is_blocked(v_uid, v_target) then raise exception 'blocked_pair'; end if;
  insert into public.imp_friends(owner_id, friend_id) values (v_uid, v_target) on conflict do nothing;
  insert into public.imp_friends(owner_id, friend_id) values (v_target, v_uid) on conflict do nothing;
  return jsonb_build_object('id', v_target, 'name', v_name);
end $fn$;

-- Off my list only: the other side keeps their row and we can still play together.
create or replace function public.imp_friend_remove(p_user uuid) returns jsonb
language plpgsql security definer set search_path to 'public' as $fn$
declare v_uid uuid := auth.uid();
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  delete from public.imp_friends where owner_id = v_uid and friend_id = p_user;
  return jsonb_build_object('removed', p_user);
end $fn$;

-- Mutual: neither one sees the other again, and no room can hold both.
create or replace function public.imp_friend_block(p_user uuid) returns jsonb
language plpgsql security definer set search_path to 'public' as $fn$
declare v_uid uuid := auth.uid();
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  if p_user = v_uid then raise exception 'self_friend'; end if;
  insert into public.imp_blocks(blocker_id, blocked_id) values (v_uid, p_user) on conflict do nothing;
  delete from public.imp_friends
   where (owner_id = v_uid and friend_id = p_user) or (owner_id = p_user and friend_id = v_uid);
  return jsonb_build_object('blocked', p_user);
end $fn$;

create or replace function public.imp_friend_unblock(p_user uuid) returns jsonb
language plpgsql security definer set search_path to 'public' as $fn$
declare v_uid uuid := auth.uid();
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  delete from public.imp_blocks where blocker_id = v_uid and blocked_id = p_user;
  return jsonb_build_object('unblocked', p_user);
end $fn$;

-- One friend or the whole selection in one call: 20 Coins each, once per 24 hours per friend.
create or replace function public.imp_coin_send(p_users uuid[]) returns jsonb
language plpgsql security definer set search_path to 'public' as $fn$
declare
  v_uid uuid := auth.uid();
  v_target uuid;
  v_ok uuid[] := '{}';
  v_skipped jsonb := '[]'::jsonb;
  v_n int; v_cost int; v_bal int;
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  perform public.imp_daily_claim();
  if p_users is null or coalesce(array_length(p_users, 1), 0) = 0 then raise exception 'nothing_to_send'; end if;
  foreach v_target in array p_users loop
    if v_target = v_uid then
      v_skipped := v_skipped || jsonb_build_array(jsonb_build_object('id', v_target, 'reason', 'self'));
    elsif not exists (select 1 from public.imp_friends where owner_id = v_uid and friend_id = v_target) then
      v_skipped := v_skipped || jsonb_build_array(jsonb_build_object('id', v_target, 'reason', 'not_friend'));
    elsif public.imp_is_blocked(v_uid, v_target) then
      v_skipped := v_skipped || jsonb_build_array(jsonb_build_object('id', v_target, 'reason', 'blocked'));
    elsif exists (select 1 from public.imp_coin_sends
                   where sender_id = v_uid and receiver_id = v_target
                     and sent_at > now() - interval '24 hours') then
      v_skipped := v_skipped || jsonb_build_array(jsonb_build_object('id', v_target, 'reason', 'wait'));
    else
      v_ok := v_ok || v_target;
    end if;
  end loop;
  v_n := coalesce(array_length(v_ok, 1), 0);
  if v_n = 0 then raise exception 'nothing_to_send'; end if;
  v_cost := v_n * 20;
  update public.imp_profiles set balance = balance - v_cost
   where id = v_uid and balance >= v_cost
   returning balance into v_bal;
  if v_bal is null then raise exception 'not_enough_coins'; end if;
  insert into public.imp_coin_sends(sender_id, receiver_id, amount)
    select v_uid, u, 20 from unnest(v_ok) u;
  update public.imp_profiles set balance = balance + 20 where id = any(v_ok);
  return jsonb_build_object('sent', v_n, 'amount', 20, 'total', v_cost, 'balance', v_bal, 'skipped', v_skipped);
end $fn$;

-- ---------------------------------------------------------------------------
-- 4. A room can never hold two people where one blocked the other, whoever owns it
-- ---------------------------------------------------------------------------

create or replace function public.imp_players_block_guard() returns trigger
language plpgsql security definer set search_path to 'public' as $fn$
begin
  if exists (select 1 from public.imp_players p
              where p.room_id = new.room_id and p.user_id <> new.user_id
                and public.imp_is_blocked(new.user_id, p.user_id)) then
    raise exception 'blocked_pair';
  end if;
  return new;
end $fn$;

drop trigger if exists imp_players_block_guard on public.imp_players;
create trigger imp_players_block_guard before insert on public.imp_players
for each row execute function public.imp_players_block_guard();

-- ---------------------------------------------------------------------------
-- 5. The balance readers pay the daily grant first, and the room list hides blocked rooms
-- ---------------------------------------------------------------------------

CREATE OR REPLACE FUNCTION public.imp_balance()
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
declare v_uid uuid := auth.uid(); v int;
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  perform public.imp_daily_claim();
  select balance into v from public.imp_profiles where id = v_uid;
  return jsonb_build_object('balance', coalesce(v, 100));
end $function$;

CREATE OR REPLACE FUNCTION public.imp_profile()
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
declare v_uid uuid := auth.uid(); v jsonb; v_pic text;
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  perform public.imp_daily_claim();
  select nullif(u.raw_user_meta_data->>'avatar_url','') into v_pic from auth.users u where u.id = v_uid;
  insert into public.imp_profiles(id, display_name, avatar)
    values (v_uid, '', v_pic) on conflict (id) do nothing;
  -- The Google picture wins when there is nothing saved, or when what is saved is
  -- not the player's own picture (a stale link from another account, for example).
  -- A picture the player picked themselves always lives in their own folder.
  if v_pic is not null then
    update public.imp_profiles set avatar = v_pic
     where id = v_uid
       and (avatar is null or avatar = '' or position(v_uid::text in avatar) = 0);
  end if;
  select jsonb_build_object('id', v_uid, 'display_name', pr.display_name, 'gender', pr.gender, 'avatar', pr.avatar,
                            'email', u.email, 'created_at', u.created_at, 'balance', pr.balance)
    into v from auth.users u left join public.imp_profiles pr on pr.id = u.id where u.id = v_uid;
  return v;
end $function$;

CREATE OR REPLACE FUNCTION public.imp_public_rooms()
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
begin
  if auth.uid() is null then raise exception 'not_authenticated'; end if;
  return coalesce((
    select jsonb_agg(jsonb_build_object(
      'id', r.id, 'code', r.code, 'name', r.name, 'mode', r.mode, 'status', r.status,
      'round_seconds', r.round_seconds, 'has_password', r.password_hash is not null,
      'max_players', r.max_players,
      'players', (select count(*) from public.imp_players p where p.room_id = r.id and p.is_active),
      'owner', coalesce((select display_name from public.imp_profiles where id = r.owner_id), 'لاعب'))
      order by r.created_at desc)
    from (select * from public.imp_rooms r0
          where is_public and status <> 'ended'
            and exists (select 1 from public.imp_players p where p.room_id = r0.id and p.is_active)
            and (r0.status <> 'lobby' or public.imp_room_last_active(r0.id) > now() - interval '15 minutes')
            and not exists (select 1 from public.imp_players pb
                             where pb.room_id = r0.id and pb.is_active
                               and public.imp_is_blocked(pb.user_id, auth.uid()))
          order by created_at desc limit 30) r
  ), '[]'::jsonb);
end $function$;

revoke all on function public.imp_daily_claim()      from public, anon;
revoke all on function public.imp_friends_list()     from public, anon;
revoke all on function public.imp_friend_add(text)   from public, anon;
revoke all on function public.imp_friend_remove(uuid) from public, anon;
revoke all on function public.imp_friend_block(uuid)  from public, anon;
revoke all on function public.imp_friend_unblock(uuid) from public, anon;
revoke all on function public.imp_coin_send(uuid[])   from public, anon;
grant execute on function public.imp_daily_claim()       to authenticated;
grant execute on function public.imp_friends_list()      to authenticated;
grant execute on function public.imp_friend_add(text)    to authenticated;
grant execute on function public.imp_friend_remove(uuid) to authenticated;
grant execute on function public.imp_friend_block(uuid)  to authenticated;
grant execute on function public.imp_friend_unblock(uuid) to authenticated;
grant execute on function public.imp_coin_send(uuid[])   to authenticated;
