-- Turns keep circling the players. The vote opens only on an agreed early vote or when the room
-- clock runs out; a player may answer once on every turn, not once per round.
alter table public.imp_answers drop constraint if exists imp_answers_pkey;
alter table public.imp_answers add constraint imp_answers_pkey primary key (round_id, user_id, turn_index);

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
  if char_length(v_text) < 1 then raise exception 'empty'; end if;
  -- no length rule and no sentence rule: the only limit is one send per turn, checked below
  if public.imp_bad(v_text) then raise exception 'bad_word'; end if;
  insert into public.imp_answers(round_id, user_id, turn_index, text) values (rd.id, v_uid, rd.turn_index, v_text);
  -- what he wrote on his turn also stays in the room's chat, so the whole round can be read back
  insert into public.imp_messages(room_id, user_id, text, is_answer) values (p_room, v_uid, v_text, true);
  perform public.imp_advance_turn(rd.id);
  return jsonb_build_object('ok', true, 'advanced', true);
end $function$
;

CREATE OR REPLACE FUNCTION public.imp_advance_turn(p_round uuid)
 RETURNS void
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
declare
  rd public.imp_rounds;
  v_len int; v_i int; v_next uuid; v_prev uuid; v_mode text; v_gap int;
begin
  select * into rd from public.imp_rounds where id = p_round for update;
  if rd.id is null or rd.phase <> 'turns' then return; end if;
  v_prev := rd.turn_order[rd.turn_index + 1];
  select mode into v_mode from public.imp_rooms where id = rd.room_id;
  if v_mode = 'remote' and v_prev is not null
     and not exists (select 1 from public.imp_answers
                      where round_id = rd.id and user_id = v_prev and turn_index = rd.turn_index) then
    update public.imp_players set score = score - 5 where room_id = rd.room_id and user_id = v_prev;
  end if;
  v_gap := greatest(0, public.imp_rule('turn_gap_seconds'));
  v_len := coalesce(array_length(rd.turn_order, 1), 0);
  v_i := rd.turn_index + 1;
  while v_i < v_len loop
    v_next := rd.turn_order[v_i + 1];
    if exists (select 1 from public.imp_players where room_id = rd.room_id and user_id = v_next and is_active) then
      update public.imp_rounds
         set phase = case when v_gap > 0 then 'gap' else 'turns' end,
             turn_index = v_i,
             turn_ends_at = case when v_gap > 0 then null else now() + interval '30 seconds' end,
             phase_ends_at = now() + make_interval(secs => v_gap)
       where id = rd.id;
      return;
    end if;
    v_i := v_i + 1;
  end loop;
  -- the turn goes back to the first player and keeps circling. It only stops for two things:
  -- an early vote the room agreed on, or the room clock running out. Nothing else opens the vote.
  v_i := 0;
  while v_i < v_len loop
    v_next := rd.turn_order[v_i + 1];
    if exists (select 1 from public.imp_players where room_id = rd.room_id and user_id = v_next and is_active) then
      update public.imp_rounds
         set phase = case when v_gap > 0 then 'gap' else 'turns' end,
             turn_index = v_i,
             turn_ends_at = case when v_gap > 0 then null else now() + interval '30 seconds' end,
             phase_ends_at = now() + make_interval(secs => v_gap)
       where id = rd.id;
      return;
    end if;
    v_i := v_i + 1;
  end loop;
end $function$
;
