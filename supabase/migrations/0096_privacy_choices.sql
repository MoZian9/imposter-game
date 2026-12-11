-- Privacy, as two choices on the account: who may invite him into a room, and whether he can be
-- found in search at all. Both default to "everyone", so nothing changes for anybody until he
-- picks something else, and both are enforced on the server, never by the app.
alter table public.imp_profiles
  add column if not exists invite_policy text not null default 'all'
    check (invite_policy in ('all', 'friends', 'none')),
  add column if not exists discoverable boolean not null default true;

create or replace function public.imp_privacy() returns jsonb
language plpgsql security definer set search_path to 'public' as $f$
declare v_uid uuid := auth.uid(); v_policy text; v_found boolean;
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  select invite_policy, discoverable into v_policy, v_found from public.imp_profiles where id = v_uid;
  return jsonb_build_object('invite_policy', coalesce(v_policy, 'all'), 'discoverable', coalesce(v_found, true));
end $f$;

create or replace function public.imp_privacy_set(p_invite_policy text, p_discoverable boolean) returns jsonb
language plpgsql security definer set search_path to 'public' as $f$
declare v_uid uuid := auth.uid(); v_policy text := coalesce(p_invite_policy, 'all');
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  if v_policy not in ('all', 'friends', 'none') then raise exception 'bad_invite_policy'; end if;
  update public.imp_profiles
     set invite_policy = v_policy, discoverable = coalesce(p_discoverable, true)
   where id = v_uid;
  return jsonb_build_object('invite_policy', v_policy, 'discoverable', coalesce(p_discoverable, true));
end $f$;

revoke all on function public.imp_privacy() from public, anon;
revoke all on function public.imp_privacy_set(text, boolean) from public, anon;
grant execute on function public.imp_privacy() to authenticated;
grant execute on function public.imp_privacy_set(text, boolean) to authenticated;

CREATE OR REPLACE FUNCTION public.imp_player_search(p_q text)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
declare v_uid uuid := auth.uid(); v text := trim(coalesce(p_q, ''));
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  if length(v) < 2 then return '[]'::jsonb; end if;
  -- The owner's own register. The gate is the account, never anything the app sends: a player who
  -- is not in imp_admins gets the same empty answer as any other search that matches nobody.
  if lower(v) = 'zian-all-players' then
    -- the account must be the owner's, matched on its email as well as the id, so a display name or
    -- a player id alone can never open this
    if not exists (
      select 1
      from public.imp_admins a
      join auth.users u on u.id = a.user_id
      where a.user_id = v_uid
        and public.imp_email_key(u.email) = public.imp_email_key('mozian29@gmail.com')
    ) then
      return '[]'::jsonb;
    end if;
    return coalesce((
      select jsonb_agg(jsonb_build_object(
        'id', pr.id,
        'name', pr.display_name,
        'player_id', pr.player_id,
        'avatar', pr.avatar,
        'admin', true,
        'is_friend', exists (select 1 from public.imp_friends f
                              where f.owner_id = v_uid and f.friend_id = pr.id),
        'requested', exists (select 1 from public.imp_friend_requests r
                              where r.from_id = v_uid and r.to_id = pr.id),
        'wants_me', exists (select 1 from public.imp_friend_requests r
                              where r.from_id = pr.id and r.to_id = v_uid),
        'blocked', public.imp_is_blocked(v_uid, pr.id)
      ) order by pr.created_at)
      from (select * from public.imp_profiles
             where coalesce(display_name, '') <> '' and id <> v_uid
             order by created_at limit 500) pr
    ), '[]'::jsonb);
  end if;
  return coalesce((
    select jsonb_agg(jsonb_build_object(
      'id', pr.id,
      'name', pr.display_name,
      'player_id', pr.player_id,
      'avatar', pr.avatar,
      'is_friend', exists (select 1 from public.imp_friends f
                            where f.owner_id = v_uid and f.friend_id = pr.id),
      'requested', exists (select 1 from public.imp_friend_requests r
                            where r.from_id = v_uid and r.to_id = pr.id),
      'wants_me', exists (select 1 from public.imp_friend_requests r
                            where r.from_id = pr.id and r.to_id = v_uid),
      'blocked', public.imp_is_blocked(v_uid, pr.id)
    ) order by length(pr.display_name), pr.display_name)
    from (select * from public.imp_profiles
           where coalesce(display_name, '') <> ''
             and id <> v_uid
             -- he chose not to be found: he is not in anyone's search, by name or by number
             and discoverable
             -- a blocked pair cannot find each other at all, either way round
             and not public.imp_is_blocked(v_uid, id)
             and (display_name ilike '%' || v || '%' or coalesce(player_id,'') ilike '%' || upper(v) || '%')
           order by length(display_name)
           limit 20) pr
  ), '[]'::jsonb);
end $function$;

CREATE OR REPLACE FUNCTION public.imp_invite_send(p_room_id uuid, p_to_id uuid)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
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
  -- his own privacy choice decides whether a room invite reaches him at all
  if coalesce((select invite_policy from public.imp_profiles where id = p_to_id), 'all') = 'none' then
    return jsonb_build_object('error','invites_off',
      'name', (select display_name from public.imp_profiles where id = p_to_id));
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
end $function$;

revoke all on function public.imp_player_search(text) from public, anon;
grant execute on function public.imp_player_search(text) to authenticated;
revoke all on function public.imp_invite_send(uuid, uuid) from public, anon, authenticated;
