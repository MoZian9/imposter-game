-- The app tells players a room closes after 15 minutes without activity, but imp_sweep_rooms only
-- ever ran for the one player who opened the rooms list, so a room whose owner never came back
-- stayed open for days. This is the server-side sweep: no auth.uid(), every idle room, every 5
-- minutes. A live room keeps imp_players.last_seen fresh (imp_sync does it on every poll, once a
-- second), so a room is only touched when nobody has been inside it for 15 minutes.
create or replace function public.imp_sweep_all_rooms() returns int
language plpgsql security definer set search_path to 'public' as $f$
declare v_n int;
begin
  update public.imp_rooms r
     set status = 'ended'
   where r.status in ('lobby', 'playing')
     and coalesce(public.imp_room_last_active(r.id), r.created_at) < now() - interval '15 minutes';
  get diagnostics v_n = row_count;
  return v_n;
end $f$;

revoke all on function public.imp_sweep_all_rooms() from public, anon, authenticated;

do $do$ begin
  if not exists (select 1 from cron.job where jobname = 'imp_sweep_all_rooms') then
    perform cron.schedule('imp_sweep_all_rooms', '*/5 * * * *', 'select public.imp_sweep_all_rooms()');
  end if;
end $do$;
