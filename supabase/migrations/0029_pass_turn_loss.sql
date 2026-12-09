-- 0029: passing a turn, and one loss number shared by a wrong vote, a failed guess and leaving.

insert into public.imp_rules(k, v) values ('round_loss_points', 20) on conflict (k) do nothing;

-- In "مع بعض" the player may hand the turn on without typing: he said it out loud.
create or replace function public.imp_pass_turn(p_room uuid)
returns jsonb
language plpgsql
security definer
set search_path to 'public'
as $$
declare v_uid uuid := auth.uid(); rd public.imp_rounds; r public.imp_rooms;
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  select * into r from public.imp_rooms where id = p_room;
  if r.id is null then raise exception 'room_not_found'; end if;
  select * into rd from public.imp_rounds where room_id = p_room and phase <> 'result' order by number desc limit 1 for update;
  if rd.id is null or rd.phase <> 'turns' then raise exception 'not_turn_phase'; end if;
  if rd.turn_order[rd.turn_index + 1] is distinct from v_uid then raise exception 'not_your_turn'; end if;
  if r.mode <> 'together' then raise exception 'write_required'; end if;
  perform public.imp_advance_turn(rd.id);
  return jsonb_build_object('passed', true);
end $$;

-- Leaving costs exactly what losing the round costs: one number, read from the rules.
create or replace function public.imp_leave_room(p_room uuid)
returns void
language plpgsql
security definer
set search_path to 'public'
as $$
declare
  v_uid uuid := auth.uid(); r public.imp_rooms; rd public.imp_rounds;
  v_next uuid; v_active int; v_loss int;
begin
  select * into r from public.imp_rooms where id = p_room for update;
  if r.id is null then return; end if;
  v_loss := public.imp_rule('round_loss_points');
  select * into rd from public.imp_rounds where room_id = p_room and phase <> 'result' order by number desc limit 1;
  update public.imp_players set is_active = false where room_id = p_room and user_id = v_uid;
  if rd.id is not null then
    update public.imp_players set score = score - v_loss where room_id = p_room and user_id = v_uid;
    if r.owner_id = v_uid then
      select user_id into v_next from public.imp_players
        where room_id = p_room and is_active and user_id <> v_uid order by joined_at limit 1;
      if v_next is not null then update public.imp_rooms set owner_id = v_next where id = p_room; end if;
    end if;
    if v_uid = any(rd.imposter_ids) then
      -- the only imposter leaving ends the game; nobody else is touched
      perform public.imp_resolve(rd.id, 'imposter_left');
      update public.imp_rooms set status = 'ended', imposter_ids = '{}' where id = p_room;
    else
      select count(*) into v_active from public.imp_players where room_id = p_room and is_active;
      if v_active < 3 then perform public.imp_cancel(rd.id); end if;
    end if;
  elsif r.owner_id = v_uid then
    select user_id into v_next from public.imp_players
      where room_id = p_room and is_active and user_id <> v_uid order by joined_at limit 1;
    if v_next is not null then update public.imp_rooms set owner_id = v_next where id = p_room;
    else update public.imp_rooms set status = 'ended' where id = p_room; end if;
  end if;
end $$;
