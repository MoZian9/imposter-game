-- The room is one word per turn, and a player leaving is written in the room for everyone,
-- with what it cost him, in the same words whether he left, was dropped, or was the imposter.
create or replace function public.imp_leave_room(p_room uuid) returns void
language plpgsql security definer set search_path to 'public' as $fn$
declare
  v_uid uuid := auth.uid(); r public.imp_rooms; rd public.imp_rounds;
  v_next uuid; v_active int; v_loss int; v_name text; v_line text;
begin
  select * into r from public.imp_rooms where id = p_room for update;
  if r.id is null then return; end if;
  v_loss := public.imp_rule('leave_penalty');
  select coalesce(display_name, 'لاعب') into v_name from public.imp_profiles where id = v_uid;
  -- one wording for every way of leaving: who, that he left, and what it cost him
  v_line := v_name || ' خرج من الروم، واتخصم منه ' || translate(v_loss::text, '0123456789', '٠١٢٣٤٥٦٧٨٩') || '.';
  select * into rd from public.imp_rounds where room_id = p_room and phase <> 'result' order by number desc limit 1;
  update public.imp_players set is_active = false where room_id = p_room and user_id = v_uid;
  if rd.id is not null then
    update public.imp_players set score = score - v_loss where room_id = p_room and user_id = v_uid;
    insert into public.imp_messages(room_id, user_id, text, is_system) values (p_room, v_uid, v_line, true);
    if v_uid = any(rd.imposter_ids) then
      -- the only imposter leaving ends the game; nobody else is touched
      perform public.imp_resolve(rd.id, 'imposter_left');
      update public.imp_rooms set status = 'ended', imposter_ids = '{}' where id = p_room;
    else
      if r.owner_id = v_uid then
        select user_id into v_next from public.imp_players
          where room_id = p_room and is_active and user_id <> v_uid order by joined_at limit 1;
        if v_next is not null then
          update public.imp_rooms set owner_id = v_next where id = p_room;
          insert into public.imp_messages(room_id, user_id, text, is_system)
          values (p_room, v_next, coalesce((select display_name from public.imp_profiles where id = v_next), 'لاعب')
                  || ' بقى صاحب الروم، ويقدر يقفله من الإعدادات.', true);
        end if;
      end if;
      select count(*) into v_active from public.imp_players where room_id = p_room and is_active;
      if v_active < 3 then perform public.imp_cancel(rd.id); end if;
    end if;
  elsif r.owner_id = v_uid then
    insert into public.imp_messages(room_id, user_id, text, is_system) values (p_room, v_uid, v_line, true);
    select user_id into v_next from public.imp_players
      where room_id = p_room and is_active and user_id <> v_uid order by joined_at limit 1;
    if v_next is not null then update public.imp_rooms set owner_id = v_next where id = p_room;
    else update public.imp_rooms set status = 'ended' where id = p_room; end if;
  end if;
end $fn$;

CREATE OR REPLACE FUNCTION public.imp_submit_answer(p_room uuid, p_text text)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
declare v_uid uuid := auth.uid(); rd public.imp_rounds; v_text text := trim(coalesce(p_text,''));
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  select * into rd from public.imp_rounds where room_id = p_room and phase <> 'result' order by number desc limit 1 for update;
  if rd.id is null or rd.phase <> 'turns' then raise exception 'not_turn_phase'; end if;
  if rd.turn_order[rd.turn_index + 1] is distinct from v_uid then raise exception 'not_your_turn'; end if;
  if exists (select 1 from public.imp_answers where round_id = rd.id and user_id = v_uid) then
    raise exception 'already_answered';
  end if;
  if char_length(v_text) < 1 then raise exception 'empty'; end if;
  -- the room is one word: anything with a space in it is refused
  if v_text ~ '\s' then raise exception 'one_word'; end if;
  if char_length(v_text) > 80 then raise exception 'too_long'; end if;
  if public.imp_bad(v_text) then raise exception 'bad_word'; end if;
  insert into public.imp_answers(round_id, user_id, turn_index, text) values (rd.id, v_uid, rd.turn_index, v_text);
  perform public.imp_advance_turn(rd.id);
  return jsonb_build_object('ok', true, 'advanced', true);
end $function$
;

CREATE OR REPLACE FUNCTION public.imp_tick(p_room uuid)
 RETURNS void
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
declare
  r public.imp_rooms; rd public.imp_rounds;
  v_missing uuid; v_out uuid; v_pause interval; v_next uuid; v_active int; v_votes int;
begin
  select * into r from public.imp_rooms where id = p_room for update;
  if r.id is null then return; end if;
  select * into rd from public.imp_rounds where room_id = p_room and phase <> 'result' order by number desc limit 1;

  -- the game clock: when the chosen room time is spent the room goes to the vote, which is the
  -- end of the game
  if r.status = 'playing' and r.started_at is not null
     and now() >= r.started_at + make_interval(secs => r.round_seconds) then
    if rd.id is not null and rd.phase not in ('voting', 'result') then
      update public.imp_rounds set phase = 'voting', phase_ends_at = now() + interval '30 seconds',
        turn_ends_at = null where id = rd.id;
      return;
    end if;
    -- when the vote is already open the clock must not swallow the votes: fall through and count them
  end if;

  if rd.id is not null then
    if r.paused_at is null then
      select user_id into v_missing from public.imp_players
        where room_id = p_room and is_active and last_seen < now() - interval '60 seconds'
        order by last_seen limit 1;
      if v_missing is not null then
        update public.imp_rooms set paused_at = now(), paused_by = v_missing where id = p_room;
        return;
      end if;
    else
      v_out := r.paused_by;
      v_pause := now() - r.paused_at;
      if exists (select 1 from public.imp_players where room_id = p_room and user_id = v_out and last_seen > r.paused_at) then
        update public.imp_rounds set phase_ends_at = phase_ends_at + v_pause,
          turn_ends_at = case when turn_ends_at is null then null else turn_ends_at + v_pause end
          where id = rd.id;
        update public.imp_rooms set paused_at = null, paused_by = null where id = p_room;
        return;
      elsif v_pause >= interval '60 seconds' then
        update public.imp_players set is_active = false, score = score - public.imp_rule('round_loss_points') where room_id = p_room and user_id = v_out;
        -- everyone sees him go, and what it cost him, in the same words as a deliberate leave
        insert into public.imp_messages(room_id, user_id, text, is_system)
        values (p_room, v_out, coalesce((select display_name from public.imp_profiles where id = v_out), 'لاعب')
                || ' خرج من الروم، واتخصم منه ' || translate(public.imp_rule('round_loss_points')::text, '0123456789', '٠١٢٣٤٥٦٧٨٩') || '.', true);
        update public.imp_rounds set phase_ends_at = phase_ends_at + interval '60 seconds',
          turn_ends_at = case when turn_ends_at is null then null else turn_ends_at + interval '60 seconds' end
          where id = rd.id;
        update public.imp_rooms set paused_at = null, paused_by = null where id = p_room;
        if r.owner_id = v_out then
          select user_id into v_next from public.imp_players
            where room_id = p_room and is_active and user_id <> v_out order by joined_at limit 1;
          if v_next is not null then update public.imp_rooms set owner_id = v_next where id = p_room; end if;
        end if;
        if v_out = any(rd.imposter_ids) then
          -- the imposter left: the round is void, a fresh one is drawn and the game goes on
          perform public.imp_resolve(rd.id, 'imposter_left');
          update public.imp_rooms set imposter_ids = '{}' where id = p_room;
          perform public.imp_next_round(p_room);
        else
          select count(*) into v_active from public.imp_players where room_id = p_room and is_active;
          if v_active < 3 then perform public.imp_cancel(rd.id); end if;
        end if;
      end if;
      return;
    end if;
  end if;

  if rd.phase = 'card' and now() >= rd.phase_ends_at then
    update public.imp_rounds set phase = 'turns', turn_index = 0, turn_ends_at = now() + interval '30 seconds', phase_ends_at = now() + interval '30 seconds' where id = rd.id;
    return;
  end if;
  if rd.phase = 'gap' and now() >= rd.phase_ends_at then
    update public.imp_rounds set phase = 'turns', turn_ends_at = now() + interval '30 seconds', phase_ends_at = now() + interval '30 seconds' where id = rd.id;
    return;
  end if;
  if rd.phase = 'turns' and rd.turn_ends_at is not null and now() >= rd.turn_ends_at then
    perform public.imp_advance_turn(rd.id);
    return;
  end if;
  if rd.phase = 'voting' then
    select count(*) into v_active from public.imp_players where room_id = p_room and is_active;
    select count(*) into v_votes from public.imp_votes v
      join public.imp_players pl on pl.room_id = p_room and pl.user_id = v.voter_id and pl.is_active
      where v.round_id = rd.id;
    if v_votes >= v_active then
      perform public.imp_finish_voting(rd.id);
    elsif public.imp_rule('vote_grace_enabled') = 1
          and now() >= rd.phase_ends_at + make_interval(secs => public.imp_rule('vote_grace_seconds')) then
      -- the settlement charges the player who never voted; charging him here too would be twice
      perform public.imp_finish_voting(rd.id);
    end if;
    return;
  end if;
  if rd.phase = 'guess' and now() >= rd.phase_ends_at then
    perform public.imp_resolve(rd.id, 'guess_timeout');
    return;
  end if;
end $function$
;
