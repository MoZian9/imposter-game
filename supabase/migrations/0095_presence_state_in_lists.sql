-- A player's state next to his name in a list: green when his game is open, orange when he is
-- sitting in a room, red when he is not in the game. It reads the presence we already keep
-- (imp_presence, written by imp_ping once a minute) and the room seats we already have.
-- Nothing new is tracked here.
create or replace function public.imp_player_state(p_user uuid) returns text
language sql stable security definer set search_path to 'public' as $f$
  select case
    when p_user is null then 'off'
    when exists (select 1 from public.imp_players ip join public.imp_rooms ir on ir.id = ip.room_id
                  where ip.user_id = p_user and ir.status in ('lobby','playing')
                    and ip.is_active and ip.last_seen > now() - interval '10 minutes') then 'room'
    -- the ping is once a minute, so two minutes of quiet still counts as open
    when exists (select 1 from public.imp_presence p
                  where p.user_id = p_user and p.last_seen > now() - interval '2 minutes') then 'on'
    else 'off' end;
$f$;

revoke all on function public.imp_player_state(uuid) from public, anon, authenticated;

create or replace function public.imp_friends_list() returns jsonb
language plpgsql security definer set search_path to 'public' as $f$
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
                              and ip.is_active and ip.last_seen > now() - interval '10 minutes'),
        'state', public.imp_player_state(f.friend_id)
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
        'created_at', r.created_at,
        'state', public.imp_player_state(r.from_id))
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
end $f$;
