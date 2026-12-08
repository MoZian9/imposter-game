-- A lobby room belongs to the table, not to the owner's session: leaving does not end it.
-- Empty rooms drop off the public list, and the owner can cancel a room that has not started.

create or replace function public.imp_leave_room(p_room uuid) returns void
language plpgsql security definer set search_path=public as $$
declare
  v_uid uuid := auth.uid();
  r public.imp_rooms;
  rd public.imp_rounds;
  v_next uuid;
  v_active int;
begin
  select * into r from public.imp_rooms where id = p_room for update;
  if r.id is null then return; end if;
  select * into rd from public.imp_rounds where room_id = p_room and phase <> 'result' order by number desc limit 1;
  update public.imp_players set is_active = false where room_id = p_room and user_id = v_uid;
  if rd.id is not null then
    update public.imp_players set score = score - 20 where room_id = p_room and user_id = v_uid;
    if r.owner_id = v_uid then
      select user_id into v_next from public.imp_players
        where room_id = p_room and is_active and user_id <> v_uid order by joined_at limit 1;
      if v_next is not null then update public.imp_rooms set owner_id = v_next where id = p_room; end if;
    end if;
    if rd.imposter_id = v_uid then
      perform public.imp_resolve(rd.id, 'imposter_left');
    else
      select count(*) into v_active from public.imp_players where room_id = p_room and is_active;
      if v_active < 3 then perform public.imp_cancel(rd.id); end if;
    end if;
  else
    -- lobby: hand the room to whoever is still there, and never end it on a leave
    if r.owner_id = v_uid then
      select user_id into v_next from public.imp_players
        where room_id = p_room and is_active and user_id <> v_uid order by joined_at limit 1;
      if v_next is not null then update public.imp_rooms set owner_id = v_next where id = p_room; end if;
    end if;
  end if;
end $$;

create or replace function public.imp_public_rooms() returns jsonb
language plpgsql security definer set search_path=public as $$
begin
  if auth.uid() is null then raise exception 'not_authenticated'; end if;
  return coalesce((
    select jsonb_agg(jsonb_build_object(
      'id', r.id, 'code', r.code, 'name', r.name, 'mode', r.mode, 'status', r.status,
      'round_seconds', r.round_seconds, 'has_password', r.password_hash is not null,
      'players', (select count(*) from public.imp_players p where p.room_id = r.id and p.is_active),
      'owner', coalesce((select display_name from public.imp_profiles where id = r.owner_id), 'لاعب'))
      order by r.created_at desc)
    from (select * from public.imp_rooms r0
          where is_public and status <> 'ended'
            and exists (select 1 from public.imp_players p where p.room_id = r0.id and p.is_active)
          order by created_at desc limit 30) r
  ), '[]'::jsonb);
end $$;

create or replace function public.imp_cancel_room(p_room uuid) returns jsonb
language plpgsql security definer set search_path=public as $$
declare v_uid uuid := auth.uid(); r public.imp_rooms;
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  select * into r from public.imp_rooms where id = p_room for update;
  if r.id is null then raise exception 'room_not_found'; end if;
  if r.owner_id <> v_uid then raise exception 'owner_only'; end if;
  if exists (select 1 from public.imp_rounds where room_id = p_room and phase <> 'result') then
    raise exception 'round_in_progress';
  end if;
  update public.imp_rooms set status = 'ended' where id = p_room;
  update public.imp_players set is_active = false where room_id = p_room;
  return jsonb_build_object('ok', true);
end $$;

grant execute on function public.imp_cancel_room(uuid) to authenticated;
