-- Two things the game already says to a player, now also said to his phone when the app is closed:
-- a gift that is waiting for him, and an invite to a room. The words are the server's, and the
-- notice is queued only when there is something to say.
create or replace function public.imp_gift_send(p_player text, p_coins integer, p_message text)
returns jsonb language plpgsql security definer set search_path to 'public' as $f$
declare
  v_uid  uuid := auth.uid();
  v_target public.imp_profiles;
  v_id   bigint;
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  if not exists (select 1 from public.imp_admins where user_id = v_uid) then
    raise exception 'owner_only';
  end if;
  if coalesce(trim(p_message), '') = '' then raise exception 'message_required'; end if;
  if p_coins is null or p_coins < 0 then raise exception 'bad_coins'; end if;

  select * into v_target from public.imp_profiles
   where lower(display_name) = lower(trim(p_player)) or player_id = trim(p_player)
   limit 1;
  if v_target.id is null then raise exception 'player_not_found'; end if;

  insert into public.imp_gifts (user_id, coins, message, note)
  values (v_target.id, coalesce(p_coins, 0), p_message, 'owner')
  returning id into v_id;

  perform public.imp_push_notify(v_target.id, 'gift', 'هدية مستنياك', p_message,
                                 jsonb_build_object('gift', v_id::text));

  return jsonb_build_object(
    'gift', v_id,
    'user_id', v_target.id,
    'display_name', v_target.display_name,
    'player_id', v_target.player_id,
    'coins', coalesce(p_coins, 0)
  );
end $f$;

create or replace function public.imp_invite_send(p_room_id uuid, p_to_id uuid)
returns jsonb language plpgsql security definer set search_path to 'public' as $f$
declare v_uid uuid := auth.uid(); v_room public.imp_rooms; v_id bigint; v_name text;
        v_from text; v_gender text; v_verb text;
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  if p_to_id = v_uid then return jsonb_build_object('error','not_friend'); end if;
  select * into v_room from public.imp_rooms where id = p_room_id;
  if v_room.id is null or v_room.owner_id <> v_uid or v_room.status = 'ended' then
    return jsonb_build_object('error','no_room');
  end if;
  if not exists (select 1 from public.imp_friends f where f.owner_id = v_uid and f.friend_id = p_to_id) then
    return jsonb_build_object('error','not_friend');
  end if;
  if exists (select 1 from public.imp_players p join public.imp_rooms r on r.id = p.room_id
              where p.user_id = p_to_id and r.status in ('lobby','playing')
                and p.is_active and p.last_seen > now() - interval '10 minutes') then
    return jsonb_build_object('error','in_room',
      'name', (select display_name from public.imp_profiles where id = p_to_id));
  end if;
  insert into public.imp_invites (room_id, from_id, to_id) values (p_room_id, v_uid, p_to_id)
  on conflict (room_id, to_id) where status = 'pending'
    do update set created_at = now(), from_id = v_uid
  returning id into v_id;
  select display_name into v_name from public.imp_profiles where id = p_to_id;

  -- the phone hears about it only if he is not already in the game looking at it
  select display_name, gender into v_from, v_gender from public.imp_profiles where id = v_uid;
  v_verb := case when v_gender = 'female' then 'بتدعوك' else 'بيدعوك' end;
  perform public.imp_push_notify(p_to_id, 'invite', 'دعوة للعب',
    coalesce(v_from, 'صاحبك') || ' ' || v_verb || ' تلعب معاه في غرفة ' || coalesce(v_room.name, v_room.code),
    jsonb_build_object('room', p_room_id::text, 'code', v_room.code));

  return jsonb_build_object('ok', true, 'invite_id', v_id, 'name', v_name,
    'room_code', v_room.code, 'room_name', v_room.name);
end $f$;
