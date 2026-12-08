-- Room options the owner actually chooses, a lobby set of chat lines, and start rules.

alter table public.imp_rooms add column if not exists max_players int not null default 12;
alter table public.imp_rooms drop constraint if exists imp_rooms_max_players_chk;
alter table public.imp_rooms add constraint imp_rooms_max_players_chk check (max_players between 3 and 20);

create or replace function public.imp_moment_of(p_phase text) returns text
language sql immutable as $$
  select case
    when coalesce(p_phase,'') = '' then 'lobby'
    when p_phase = 'voting' then 'vote'
    when p_phase in ('guess','result') then 'result'
    else 'talk'
  end
$$;

alter table public.imp_phrases drop constraint if exists imp_phrases_moment_chk;
alter table public.imp_phrases add constraint imp_phrases_moment_chk check (moment in ('lobby','talk','vote','result'));

insert into public.imp_phrases(text, moment) values
  ('استنوا هجيب صاحبي','lobby'),
  ('يلا ابدأ','lobby'),
  ('مستنيين مين؟','lobby'),
  ('تعالوا نلعب','lobby'),
  ('أنا جاهز','lobby')
on conflict do nothing;

create or replace function public.imp_create_room(p_name text, p_mode text, p_round_seconds int,
  p_password text default null, p_is_public boolean default false, p_max_players int default 12)
returns jsonb language plpgsql security definer set search_path=public, extensions as $$
declare
  v_uid uuid := auth.uid();
  v_room public.imp_rooms;
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  if p_mode not in ('together','remote') then raise exception 'bad_mode'; end if;
  if p_round_seconds < 60 or p_round_seconds > 7200 then raise exception 'bad_duration'; end if;
  if p_max_players < 3 or p_max_players > 20 then raise exception 'bad_max'; end if;
  if exists (select 1 from public.imp_players p join public.imp_rounds rd on rd.room_id = p.room_id
             where p.user_id = v_uid and rd.phase <> 'result') then
    raise exception 'already_in_game';
  end if;
  insert into public.imp_rooms(code, name, owner_id, mode, round_seconds, password_hash, is_public, max_players)
  values (public.imp_new_code(), coalesce(nullif(trim(p_name),''),'روم'),
          v_uid, p_mode, p_round_seconds,
          case when p_password is null or trim(p_password) = '' then null
               else crypt(p_password, gen_salt('bf')) end,
          coalesce(p_is_public, false), p_max_players)
  returning * into v_room;
  insert into public.imp_players(room_id, user_id) values (v_room.id, v_uid);
  return jsonb_build_object('room_id', v_room.id, 'code', v_room.code, 'max_players', v_room.max_players);
end $$;

create or replace function public.imp_public_rooms() returns jsonb
language plpgsql security definer set search_path=public as $$
begin
  if auth.uid() is null then raise exception 'not_authenticated'; end if;
  return coalesce((
    select jsonb_agg(jsonb_build_object(
      'id', r.id, 'code', r.code, 'name', r.name, 'mode', r.mode, 'status', r.status,
      'round_seconds', r.round_seconds, 'has_password', r.password_hash is not null,
      'max_players', r.max_players,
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
