-- Display names are unique per player, and a room that never started dies after 15 quiet minutes.

create unique index if not exists imp_profiles_name_uniq
  on public.imp_profiles (lower(display_name)) where coalesce(display_name,'') <> '';

create or replace function public.imp_profile_upsert(p_name text, p_gender text default null, p_avatar text default null)
returns jsonb language plpgsql security definer set search_path=public as $$
declare v_uid uuid := auth.uid(); v_name text := trim(coalesce(p_name,''));
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  if char_length(v_name) < 2 or char_length(v_name) > 24 then raise exception 'bad_name'; end if;
  if exists (select 1 from public.imp_profiles where lower(display_name) = lower(v_name) and id <> v_uid) then
    raise exception 'name_taken';
  end if;
  insert into public.imp_profiles(id, display_name, gender, avatar)
  values (v_uid, v_name, p_gender, p_avatar)
  on conflict (id) do update set display_name = excluded.display_name,
     gender = coalesce(excluded.gender, public.imp_profiles.gender),
     avatar = coalesce(excluded.avatar, public.imp_profiles.avatar);
  return jsonb_build_object('id', v_uid, 'display_name', v_name);
end $$;

create or replace function public.imp_room_last_active(p_room uuid) returns timestamptz
language sql security definer set search_path=public as $$
  select greatest(r.created_at, coalesce((select max(p.last_seen) from public.imp_players p where p.room_id = r.id), r.created_at))
  from public.imp_rooms r where r.id = p_room
$$;

create or replace function public.imp_room_alive(p_room uuid) returns boolean
language sql security definer set search_path=public as $$
  select case
    when r.id is null then false
    when r.status <> 'lobby' then true
    else coalesce(public.imp_room_last_active(r.id) > now() - interval '15 minutes', false)
  end
  from public.imp_rooms r where r.id = p_room
$$;

create or replace function public.imp_public_rooms() returns jsonb
language plpgsql security definer set search_path=public as $$
begin
  if auth.uid() is null then raise exception 'not_authenticated'; end if;
  return coalesce((
    select jsonb_agg(jsonb_build_object(
      'id', r.id, 'code', r.code, 'name', r.name, 'mode', r.mode, 'status', r.status,
      'round_seconds', r.round_seconds, 'has_password', r.password_hash is not null,
      'players', (select count(*) from public.imp_players p where p.room_id = r.id and p.is_active),
      'owner', coalesce((select display_name from public.imp_profiles where id = r.owner_id), 'لاعب'))
      order by r.created_at desc)
    from (select * from public.imp_rooms r0
          where is_public and status <> 'ended'
            and exists (select 1 from public.imp_players p where p.room_id = r0.id and p.is_active)
            and (r0.status <> 'lobby' or public.imp_room_last_active(r0.id) > now() - interval '15 minutes')
          order by created_at desc limit 30) r
  ), '[]'::jsonb);
end $$;
