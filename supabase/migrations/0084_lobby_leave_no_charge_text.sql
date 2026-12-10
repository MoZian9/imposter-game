-- Leaving a lobby (no round running) charges nothing, so its banner must not claim a deduction.
-- The 20-coin penalty and its wording stay exactly as they were for a leave during a round.
CREATE OR REPLACE FUNCTION public.imp_leave_room(p_room uuid)
 RETURNS void
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
declare
  v_uid uuid := auth.uid(); r public.imp_rooms; rd public.imp_rounds;
  v_next uuid; v_active int; v_loss int; v_name text; v_line text; v_plain text;
begin
  select * into r from public.imp_rooms where id = p_room for update;
  if r.id is null then return; end if;
  v_loss := public.imp_rule('leave_penalty');
  select coalesce(display_name, 'لاعب') into v_name from public.imp_profiles where id = v_uid;
  -- one wording for every way of leaving: who, that he left, and what it cost him
  v_line := v_name || ' خرج من الروم، واتخصم منه ' || translate(v_loss::text, '0123456789', '٠١٢٣٤٥٦٧٨٩') || '.';
  -- before a round starts nothing is charged, so the lobby wording carries no amount
  v_plain := v_name || ' خرج من الروم.';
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
    insert into public.imp_messages(room_id, user_id, text, is_system) values (p_room, v_uid, v_plain, true);
    select user_id into v_next from public.imp_players
      where room_id = p_room and is_active and user_id <> v_uid order by joined_at limit 1;
    if v_next is not null then update public.imp_rooms set owner_id = v_next where id = p_room;
    else update public.imp_rooms set status = 'ended' where id = p_room; end if;
  end if;
end $function$;
