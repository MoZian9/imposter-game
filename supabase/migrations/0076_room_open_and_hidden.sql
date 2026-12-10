-- Two things the owner reported from live use.
--
-- 1. The invite picker offered rooms that were already dead. Room expiry is lazy in this schema:
--    a room only turns 'ended' when someone tries to join it, so an abandoned lobby stayed 'lobby'
--    for hours and imp_my_rooms handed it straight to the picker. Both functions now sweep the
--    caller's own rooms first and only return a room that is open right now: still lobby/playing,
--    last activity inside fifteen minutes, and at least one active seat.
--
-- 2. A hidden room (is_public = false) is reachable by code and by password, but it has to show up
--    in its owner's own list, marked, so he can find it again. The public list now returns the
--    caller's own rooms too, with 'mine' and 'is_public' so the app can mark the hidden ones. For
--    everybody else nothing changes: is_public = false is still never in the list.

create or replace function public.imp_sweep_rooms(p_owner uuid)
returns void
language sql security definer set search_path to 'public'
as $fn$
  update public.imp_rooms r
     set status = 'ended'
   where r.owner_id = p_owner
     and r.status in ('lobby','playing')
     and coalesce(public.imp_room_last_active(r.id), r.created_at) < now() - interval '15 minutes';
$fn$;

revoke all on function public.imp_sweep_rooms(uuid) from public;
grant execute on function public.imp_sweep_rooms(uuid) to authenticated;

create or replace function public.imp_my_rooms()
returns jsonb
language plpgsql security definer set search_path to 'public'
as $fn$
declare v_uid uuid := auth.uid();
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  perform public.imp_sweep_rooms(v_uid);
  return coalesce((
    select jsonb_agg(jsonb_build_object(
      'room_id', r.id, 'code', r.code, 'name', r.name, 'status', r.status,
      'is_public', r.is_public,
      'players', (select count(*) from public.imp_players p where p.room_id = r.id and p.is_active),
      'max_players', r.max_players) order by r.created_at desc)
    from public.imp_rooms r
    where r.owner_id = v_uid
      and r.status in ('lobby','playing')
      and coalesce(public.imp_room_last_active(r.id), r.created_at) > now() - interval '15 minutes'
      and exists (select 1 from public.imp_players p where p.room_id = r.id and p.is_active)), '[]'::jsonb);
end $fn$;

create or replace function public.imp_public_rooms()
returns jsonb
language plpgsql security definer set search_path to 'public'
as $fn$
declare v_uid uuid := auth.uid();
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  perform public.imp_sweep_rooms(v_uid);
  return coalesce((
    select jsonb_agg(jsonb_build_object(
      'id', r.id, 'code', r.code, 'name', r.name, 'mode', r.mode, 'status', r.status,
      'round_seconds', r.round_seconds, 'has_password', r.password_hash is not null,
      'max_players', r.max_players, 'is_public', r.is_public,
      'mine', r.owner_id = v_uid,
      'players', (select count(*) from public.imp_players p where p.room_id = r.id and p.is_active),
      'owner', coalesce((select display_name from public.imp_profiles where id = r.owner_id), 'لاعب'))
      order by (r.owner_id = v_uid and not r.is_public) desc, r.created_at desc)
    from (select * from public.imp_rooms r0
          where status <> 'ended'
            and (is_public or owner_id = v_uid)
            and exists (select 1 from public.imp_players p where p.room_id = r0.id and p.is_active)
            and coalesce(public.imp_room_last_active(r0.id), r0.created_at) > now() - interval '15 minutes'
            and not exists (select 1 from public.imp_players pb
                             where pb.room_id = r0.id and pb.is_active
                               and public.imp_is_blocked(pb.user_id, v_uid))
          order by created_at desc limit 30) r
  ), '[]'::jsonb);
end $fn$;
