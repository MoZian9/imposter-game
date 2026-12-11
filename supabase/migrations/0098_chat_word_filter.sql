-- The terms promise a word filter on the room chat, and only the answers had it. Same filter, same
-- refusal, so a message with a blocked word never reaches the room.
CREATE OR REPLACE FUNCTION public.imp_send_message(p_room uuid, p_text text)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
declare v_uid uuid := auth.uid(); r public.imp_rooms; v_text text; g record;
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  select * into r from public.imp_rooms where id = p_room;
  if r.id is null then raise exception 'room_not_found'; end if;
  if not exists (select 1 from public.imp_players where room_id = p_room and user_id = v_uid and is_active) then
    raise exception 'not_in_room';
  end if;
  if r.mode <> 'together' then raise exception 'chat_together_only'; end if;
  v_text := btrim(coalesce(p_text, ''));
  if v_text = '' then raise exception 'empty_message'; end if;
  -- the same word filter the answers go through: a message with a blocked word never lands
  if public.imp_bad(v_text) then raise exception 'bad_word'; end if;
  select * into g from public.imp_chat_gate(p_room, v_uid);
  insert into public.imp_messages(room_id, user_id, text, round_id, turn_seq) values (p_room, v_uid, v_text, g.o_round, g.o_seq);
  return jsonb_build_object('ok', true);
end $function$;

revoke all on function public.imp_send_message(uuid, text) from public, anon, authenticated;
