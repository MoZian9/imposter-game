-- 0018_friend_search.sql
-- Friends are found by searching, not by typing a name and hoping: the app asks for matches
-- and gets people back with their picture, their name and where they already stand with you.

create or replace function public.imp_player_search(p_q text) returns jsonb
language plpgsql security definer set search_path to 'public' as $fn$
declare v_uid uuid := auth.uid(); v text := trim(coalesce(p_q, ''));
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  if length(v) < 2 then return '[]'::jsonb; end if;
  return coalesce((
    select jsonb_agg(jsonb_build_object(
      'id', pr.id,
      'name', pr.display_name,
      'avatar', pr.avatar,
      'is_friend', exists (select 1 from public.imp_friends f
                            where f.owner_id = v_uid and f.friend_id = pr.id),
      'blocked', public.imp_is_blocked(v_uid, pr.id)
    ) order by length(pr.display_name), pr.display_name)
    from (select * from public.imp_profiles
           where coalesce(display_name, '') <> ''
             and id <> v_uid
             and display_name ilike '%' || v || '%'
           order by length(display_name)
           limit 20) pr
  ), '[]'::jsonb);
end $fn$;

-- Adding someone you found in the search: by id, because the row already is the person.
create or replace function public.imp_friend_add_by_id(p_user uuid) returns jsonb
language plpgsql security definer set search_path to 'public' as $fn$
declare v_uid uuid := auth.uid(); v_name text;
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  if p_user = v_uid then raise exception 'self_friend'; end if;
  select display_name into v_name from public.imp_profiles where id = p_user;
  if v_name is null then raise exception 'no_such_player'; end if;
  if public.imp_is_blocked(v_uid, p_user) then raise exception 'blocked_pair'; end if;
  insert into public.imp_friends(owner_id, friend_id) values (v_uid, p_user) on conflict do nothing;
  insert into public.imp_friends(owner_id, friend_id) values (p_user, v_uid) on conflict do nothing;
  return jsonb_build_object('id', p_user, 'name', v_name);
end $fn$;

revoke all on function public.imp_player_search(text) from public, anon;
revoke all on function public.imp_friend_add_by_id(uuid) from public, anon;
grant execute on function public.imp_player_search(text) to authenticated;
grant execute on function public.imp_friend_add_by_id(uuid) to authenticated;
