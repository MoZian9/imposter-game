-- No length rule at all. One send per turn is the only limit, and it is the already_answered check.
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
  -- no length rule and no sentence rule: the only limit is one send per turn, checked below
  if public.imp_bad(v_text) then raise exception 'bad_word'; end if;
  insert into public.imp_answers(round_id, user_id, turn_index, text) values (rd.id, v_uid, rd.turn_index, v_text);
  perform public.imp_advance_turn(rd.id);
  return jsonb_build_object('ok', true, 'advanced', true);
end $function$
;
