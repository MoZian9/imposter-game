-- Ended rooms used to stay in the database forever. The owner approved deleting an ended room, with
-- its players, rounds, messages, answers, votes, secrets, guesses and invites, 7 days after the
-- room was last active. The room's own children all cascade from imp_rooms, so one delete is enough.
-- The clock is the room's last activity: a room only becomes 'ended' after 15 idle minutes, so this
-- is the same moment within a quarter of an hour. Runs daily at 04:00 Cairo; the database is in UTC,
-- so the schedule is 02:00.
create or replace function public.imp_purge_rooms(p_days int default 7) returns jsonb
language plpgsql security definer set search_path to 'public' as $f$
declare v_ids uuid[]; v_rooms int; v_players int; v_rounds int; v_msgs int;
begin
  select array_agg(r.id) into v_ids
    from public.imp_rooms r
   where r.status = 'ended'
     and coalesce(public.imp_room_last_active(r.id), r.created_at) < now() - make_interval(days => p_days)
     -- a room that still has a round in progress is never touched, whatever its status says
     and not exists (select 1 from public.imp_rounds rd
                      where rd.room_id = r.id and rd.phase <> 'result');
  if v_ids is null then
    return jsonb_build_object('rooms', 0, 'players', 0, 'rounds', 0, 'messages', 0);
  end if;
  select count(*) into v_players from public.imp_players  where room_id = any(v_ids);
  select count(*) into v_rounds  from public.imp_rounds   where room_id = any(v_ids);
  select count(*) into v_msgs    from public.imp_messages where room_id = any(v_ids);
  v_rooms := coalesce(array_length(v_ids, 1), 0);
  delete from public.imp_rooms where id = any(v_ids);
  return jsonb_build_object('rooms', v_rooms, 'players', v_players, 'rounds', v_rounds, 'messages', v_msgs);
end $f$;

revoke all on function public.imp_purge_rooms(int) from public, anon, authenticated;

do $do$ begin
  if not exists (select 1 from cron.job where jobname = 'imp_purge_rooms') then
    perform cron.schedule('imp_purge_rooms', '0 2 * * *', 'select public.imp_purge_rooms()');
  end if;
end $do$;
