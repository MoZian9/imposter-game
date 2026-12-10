-- Inviting a friend into a room: the invite lives on the server, the friend answers it in the app.
create table if not exists public.imp_invites (
  id             bigserial primary key,
  room_id        uuid not null references public.imp_rooms(id) on delete cascade,
  from_id        uuid not null references auth.users(id) on delete cascade,
  to_id          uuid not null references auth.users(id) on delete cascade,
  status         text not null default 'pending'
                 check (status in ('pending','accepted','declined','cancelled')),
  seen_by_sender boolean not null default false,
  created_at     timestamptz not null default now(),
  answered_at    timestamptz
);
alter table public.imp_invites enable row level security;
create unique index if not exists imp_invites_one_pending
  on public.imp_invites (room_id, to_id) where status = 'pending';

CREATE OR REPLACE FUNCTION public.imp_friends_list()
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
declare v_uid uuid := auth.uid(); v_bal int; v_name text; v_pid text;
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  perform public.imp_daily_claim();
  select balance, display_name into v_bal, v_name from public.imp_profiles where id = v_uid;
  select player_id into v_pid from public.imp_profiles where id = v_uid;
  return jsonb_build_object(
    'me', jsonb_build_object('id', v_uid, 'name', coalesce(v_name, ''), 'balance', coalesce(v_bal, 100), 'player_id', v_pid),
    'send_amount', 20,
    'daily_amount', 100,
    'daily_available', (select coalesce(daily_claimed_on, date '2000-01-01') < (now() at time zone 'Africa/Cairo')::date
                          from public.imp_profiles where id = v_uid),
    'friends', coalesce((
      select jsonb_agg(jsonb_build_object(
        'id', f.friend_id,
        'name', coalesce(pr.display_name, 'لاعب'),
        'avatar', pr.avatar,
        'player_id', pr.player_id,
        'last_sent_at', ls.at,
        'can_send', (ls.at is null or ls.at < now() - interval '24 hours'),
        'in_room', exists (select 1 from public.imp_players ip join public.imp_rooms ir on ir.id = ip.room_id
                            where ip.user_id = f.friend_id and ir.status in ('lobby','playing')
                              and ip.last_seen > now() - interval '10 minutes')
      ) order by coalesce(pr.display_name, ''))
      from public.imp_friends f
      left join public.imp_profiles pr on pr.id = f.friend_id
      left join lateral (select max(s.sent_at) as at from public.imp_coin_sends s
                          where s.sender_id = v_uid and s.receiver_id = f.friend_id) ls on true
      where f.owner_id = v_uid
        and not public.imp_is_blocked(v_uid, f.friend_id)), '[]'::jsonb),
    'requests', coalesce((
      select jsonb_agg(jsonb_build_object(
        'id', r.from_id,
        'name', coalesce(pr.display_name, 'لاعب'),
        'avatar', pr.avatar,
        'player_id', pr.player_id,
        'created_at', r.created_at)
        order by r.created_at desc)
      from public.imp_friend_requests r
      left join public.imp_profiles pr on pr.id = r.from_id
      where r.to_id = v_uid
        and not public.imp_is_blocked(v_uid, r.from_id)), '[]'::jsonb),
    'blocked', coalesce((
      select jsonb_agg(jsonb_build_object(
        'id', b.blocked_id,
        'name', coalesce((select display_name from public.imp_profiles where id = b.blocked_id), 'لاعب'))
        order by b.created_at desc)
      from public.imp_blocks b where b.blocker_id = v_uid), '[]'::jsonb)
  );
end $function$
;

-- rooms the player can invite into
create or replace function public.imp_my_rooms()
returns jsonb
language plpgsql security definer set search_path to 'public'
as $fn$
declare v_uid uuid := auth.uid();
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  return coalesce((
    select jsonb_agg(jsonb_build_object(
      'room_id', r.id, 'code', r.code, 'name', r.name, 'status', r.status,
      'players', (select count(*) from public.imp_players p where p.room_id = r.id),
      'max_players', r.max_players) order by r.created_at desc)
    from public.imp_rooms r
    where r.owner_id = v_uid and r.status in ('lobby','playing')), '[]'::jsonb);
end $fn$;

create or replace function public.imp_invite_send(p_room_id uuid, p_to_id uuid)
returns jsonb
language plpgsql security definer set search_path to 'public'
as $fn$
declare v_uid uuid := auth.uid(); v_room public.imp_rooms; v_id bigint; v_name text;
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  if p_to_id = v_uid then return jsonb_build_object('error','not_friend'); end if;
  select * into v_room from public.imp_rooms where id = p_room_id;
  if v_room.id is null or v_room.owner_id <> v_uid or v_room.status = 'ended' then
    return jsonb_build_object('error','no_room');
  end if;
  if not exists (select 1 from public.imp_friends f where f.owner_id = v_uid and f.friend_id = p_to_id) then
    return jsonb_build_object('error','not_friend');
  end if;
  if exists (select 1 from public.imp_players p join public.imp_rooms r on r.id = p.room_id
              where p.user_id = p_to_id and r.status in ('lobby','playing')
                and p.last_seen > now() - interval '10 minutes') then
    return jsonb_build_object('error','in_room',
      'name', (select display_name from public.imp_profiles where id = p_to_id));
  end if;
  insert into public.imp_invites (room_id, from_id, to_id) values (p_room_id, v_uid, p_to_id)
  on conflict (room_id, to_id) where status = 'pending'
    do update set created_at = now(), from_id = v_uid
  returning id into v_id;
  select display_name into v_name from public.imp_profiles where id = p_to_id;
  return jsonb_build_object('ok', true, 'invite_id', v_id, 'name', v_name,
    'room_code', v_room.code, 'room_name', v_room.name);
end $fn$;

create or replace function public.imp_invites_pending()
returns jsonb
language plpgsql security definer set search_path to 'public'
as $fn$
declare v_uid uuid := auth.uid();
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  return coalesce((
    select jsonb_agg(jsonb_build_object(
      'id', i.id,
      'from_name', coalesce(pr.display_name, 'صاحبك'),
      'from_player_id', pr.player_id,
      'room_name', r.name, 'room_code', r.code, 'mode', r.mode,
      'players', (select count(*) from public.imp_players p where p.room_id = r.id),
      'max_players', r.max_players,
      'created_at', i.created_at) order by i.created_at desc)
    from public.imp_invites i
    join public.imp_rooms r on r.id = i.room_id
    left join public.imp_profiles pr on pr.id = i.from_id
    where i.to_id = v_uid and i.status = 'pending' and r.status <> 'ended'), '[]'::jsonb);
end $fn$;

create or replace function public.imp_invite_answer(p_id bigint, p_accept boolean)
returns jsonb
language plpgsql security definer set search_path to 'public'
as $fn$
declare v_uid uuid := auth.uid(); v_inv public.imp_invites; v_room public.imp_rooms; v_count int;
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  select * into v_inv from public.imp_invites where id = p_id and to_id = v_uid and status = 'pending';
  if v_inv.id is null then return jsonb_build_object('error','gone'); end if;
  if not p_accept then
    update public.imp_invites set status = 'declined', answered_at = now() where id = v_inv.id;
    return jsonb_build_object('ok', true, 'declined', true);
  end if;
  select * into v_room from public.imp_rooms where id = v_inv.room_id;
  if v_room.id is null or v_room.status = 'ended' then
    update public.imp_invites set status = 'cancelled', answered_at = now() where id = v_inv.id;
    return jsonb_build_object('error','room_gone');
  end if;
  if exists (select 1 from public.imp_players p join public.imp_rooms r on r.id = p.room_id
              where p.user_id = v_uid and r.id <> v_inv.room_id and r.status in ('lobby','playing')
                and p.last_seen > now() - interval '10 minutes') then
    return jsonb_build_object('error','in_room');
  end if;
  select count(*) into v_count from public.imp_players where room_id = v_room.id;
  if v_count >= v_room.max_players
     and not exists (select 1 from public.imp_players where room_id = v_room.id and user_id = v_uid) then
    return jsonb_build_object('error','room_full');
  end if;
  insert into public.imp_players (room_id, user_id, is_active, last_seen)
  values (v_room.id, v_uid, true, now())
  on conflict (room_id, user_id) do update set is_active = true, last_seen = now();
  update public.imp_invites set status = 'accepted', answered_at = now() where id = v_inv.id;
  return jsonb_build_object('ok', true, 'room_id', v_room.id, 'code', v_room.code);
end $fn$;

-- what the sender has not been told yet: accepted or declined
create or replace function public.imp_invite_outcomes()
returns jsonb
language plpgsql security definer set search_path to 'public'
as $fn$
declare v_uid uuid := auth.uid(); v_out jsonb;
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  select coalesce(jsonb_agg(jsonb_build_object('id', i.id, 'name', coalesce(pr.display_name,'صاحبك'),
           'status', i.status, 'room_code', r.code) order by i.answered_at desc), '[]'::jsonb)
    into v_out
    from public.imp_invites i
    left join public.imp_profiles pr on pr.id = i.to_id
    left join public.imp_rooms r on r.id = i.room_id
    where i.from_id = v_uid and i.status in ('accepted','declined') and not i.seen_by_sender;
  update public.imp_invites set seen_by_sender = true
    where from_id = v_uid and status in ('accepted','declined') and not seen_by_sender;
  return v_out;
end $fn$;
