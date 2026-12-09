-- Friends, as he stated the rule: removing reaches both sides and the person shows up in search
-- again; blocking hides both of them from each other everywhere; an accept can never be refused
-- while the request it answers stays pending.
create or replace function public.imp_friend_remove(p_user uuid) returns jsonb
language plpgsql security definer set search_path to 'public' as $fn$
declare v_uid uuid := auth.uid();
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  delete from public.imp_friends
   where (owner_id = v_uid and friend_id = p_user) or (owner_id = p_user and friend_id = v_uid);
  delete from public.imp_friend_requests
   where (from_id = v_uid and to_id = p_user) or (from_id = p_user and to_id = v_uid);
  return jsonb_build_object('removed', p_user);
end $fn$;

create or replace function public.imp_friend_add_by_id(p_user uuid) returns jsonb
language plpgsql security definer set search_path to 'public' as $fn$
declare v_uid uuid := auth.uid(); v_name text;
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  if p_user = v_uid then raise exception 'self_friend'; end if;
  select display_name into v_name from public.imp_profiles where id = p_user;
  if v_name is null then raise exception 'no_such_player'; end if;
  if public.imp_is_blocked(v_uid, p_user) then raise exception 'blocked_pair'; end if;
  -- Already friends: repair the other side if it is missing, clear anything still pending
  -- between the two, and answer as friends. Never leave a request that cannot be answered.
  if exists (select 1 from public.imp_friends where owner_id = v_uid and friend_id = p_user) then
    insert into public.imp_friends(owner_id, friend_id) values (p_user, v_uid) on conflict do nothing;
    delete from public.imp_friend_requests
     where (from_id = p_user and to_id = v_uid) or (from_id = v_uid and to_id = p_user);
    return jsonb_build_object('id', p_user, 'name', v_name, 'status', 'friends');
  end if;
  -- he asked me first: adding back is the accept
  if exists (select 1 from public.imp_friend_requests where from_id = p_user and to_id = v_uid) then
    insert into public.imp_friends(owner_id, friend_id) values (v_uid, p_user) on conflict do nothing;
    insert into public.imp_friends(owner_id, friend_id) values (p_user, v_uid) on conflict do nothing;
    delete from public.imp_friend_requests
     where (from_id = p_user and to_id = v_uid) or (from_id = v_uid and to_id = p_user);
    return jsonb_build_object('id', p_user, 'name', v_name, 'status', 'friends');
  end if;
  insert into public.imp_friend_requests(from_id, to_id) values (v_uid, p_user) on conflict do nothing;
  return jsonb_build_object('id', p_user, 'name', v_name, 'status', 'requested');
end $fn$;

-- Repair what the old behaviour left behind: requests that can never be completed, and
-- friendships that only exist on one side.
delete from public.imp_friend_requests r
 where r.from_id = r.to_id
    or public.imp_is_blocked(r.from_id, r.to_id)
    or (exists (select 1 from public.imp_friends f where f.owner_id = r.from_id and f.friend_id = r.to_id)
        and exists (select 1 from public.imp_friends f where f.owner_id = r.to_id and f.friend_id = r.from_id));

delete from public.imp_friends f
 where not exists (select 1 from public.imp_friends g where g.owner_id = f.friend_id and g.friend_id = f.owner_id);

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
             -- a blocked pair cannot find each other at all, either way round
             and not public.imp_is_blocked(v_uid, id)
             and (display_name ilike '%' || v || '%' or coalesce(player_id,'') ilike '%' || upper(v) || '%')
           order by length(display_name)
           limit 20) pr
  ), '[]'::jsonb);
end $function$
;
