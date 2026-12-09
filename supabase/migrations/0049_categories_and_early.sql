-- The room is created with the categories its owner picked; empty means every category.
alter table public.imp_rooms add column if not exists categories text[];
drop function if exists public.imp_create_room(text, text, integer, text, boolean, integer, integer);
CREATE OR REPLACE FUNCTION public.imp_create_room(p_name text, p_mode text, p_round_seconds integer, p_password text DEFAULT NULL::text, p_is_public boolean DEFAULT false, p_max_players integer DEFAULT 12, p_imposter_count integer DEFAULT 1, p_categories text[] DEFAULT NULL::text[])
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public', 'extensions'
AS $function$
declare
  v_uid uuid := auth.uid();
  v_room public.imp_rooms;
  v_imp int;
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  if p_mode not in ('together','remote') then raise exception 'bad_mode'; end if;
  if p_round_seconds < 60 or p_round_seconds > 7200 then raise exception 'bad_duration'; end if;
  if p_max_players < 1 then raise exception 'bad_max'; end if;
  v_imp := least(greatest(coalesce(p_imposter_count, 1), 1), public.imp_imposter_limit(p_max_players));
  if exists (select 1 from public.imp_players p join public.imp_rounds rd on rd.room_id = p.room_id
             where p.user_id = v_uid and rd.phase <> 'result') then
    raise exception 'already_in_game';
  end if;
  insert into public.imp_rooms(code, name, owner_id, mode, round_seconds, password_hash, is_public, max_players, imposter_count, categories)
  values (public.imp_new_code(), coalesce(nullif(trim(p_name),''),'روم'),
          v_uid, p_mode, p_round_seconds,
          case when p_password is null or trim(p_password) = '' then null
               else crypt(p_password, gen_salt('bf')) end,
          coalesce(p_is_public, false), p_max_players, v_imp,
          nullif(p_categories, '{}'::text[]))
  returning * into v_room;
  insert into public.imp_players(room_id, user_id) values (v_room.id, v_uid);
  return jsonb_build_object('room_id', v_room.id, 'code', v_room.code, 'max_players', v_room.max_players,
                            'imposter_count', v_room.imposter_count,
                            'imposter_limit', public.imp_imposter_limit(p_max_players),
                            'categories', to_jsonb(coalesce(v_room.categories, '{}'::text[])));
end $function$
;

CREATE OR REPLACE FUNCTION public.imp_next_round(p_room uuid)
 RETURNS uuid
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
declare
  r public.imp_rooms; w public.imp_words; v_order uuid[]; v_num int; v_rid uuid;
  v_set uuid[]; v_need int; v_count int;
begin
  select * into r from public.imp_rooms where id = p_room for update;
  -- anything still open belongs to the round that just ended
  update public.imp_rounds set phase = 'result',
    result = coalesce(result, jsonb_build_object('reason', 'next_round'))
   where room_id = p_room and phase <> 'result';
  select count(*) into v_count from public.imp_players where room_id = p_room and is_active;
  select coalesce(array_agg(u), '{}') into v_set from unnest(coalesce(r.imposter_ids, '{}')) u
    join public.imp_players pl on pl.room_id = p_room and pl.user_id = u and pl.is_active;
  v_need := least(greatest(coalesce(r.imposter_count, 1), 1), public.imp_imposter_limit(v_count));
  if coalesce(array_length(v_set, 1), 0) = 0 then
    select array_agg(user_id) into v_set from (
      select user_id from public.imp_players where room_id = p_room and is_active order by random() limit v_need) z;
  elsif coalesce(array_length(v_set, 1), 0) > v_need then
    v_set := v_set[1:v_need];
  end if;
  update public.imp_rooms set imposter_ids = v_set, imposter_count = v_need,
    vote_requested_at = null, vote_requested_by = null where id = p_room;
  select * into w from public.imp_words
   where coalesce(cardinality(r.categories), 0) = 0 or category = any(r.categories)
   order by random() limit 1;
  select array_agg(user_id order by random()) into v_order from public.imp_players where room_id = p_room and is_active;
  select coalesce(max(number), 0) + 1 into v_num from public.imp_rounds where room_id = p_room;
  insert into public.imp_rounds(room_id, number, phase, phase_ends_at, turn_order, imposter_id, imposter_ids)
  values (p_room, v_num, 'card', now() + interval '15 seconds', v_order, v_set[1], v_set) returning id into v_rid;
  insert into public.imp_round_secrets(round_id, word, category) values (v_rid, w.word, w.category);
  return v_rid;
end $function$
;

CREATE OR REPLACE FUNCTION public.imp_request_early(p_room uuid)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
declare v_uid uuid := auth.uid(); r public.imp_rooms; rd public.imp_rounds; v_active int;
begin
  select * into r from public.imp_rooms where id = p_room for update;
  if r.id is null then raise exception 'room_not_found'; end if;
  if not exists (select 1 from public.imp_players pl where pl.room_id = p_room and pl.user_id = v_uid and pl.is_active) then
    raise exception 'not_in_room';
  end if;
  if r.status <> 'playing' then raise exception 'not_playing'; end if;
  select * into rd from public.imp_rounds where room_id = p_room and phase <> 'result' order by number desc limit 1;
  if rd.id is null or rd.phase = 'voting' then raise exception 'not_now'; end if;
  delete from public.imp_early where round_id = rd.id;
  insert into public.imp_early(round_id, user_id, yes) values (rd.id, v_uid, true) on conflict do nothing;
  update public.imp_rooms set vote_requested_at = now(), vote_requested_by = v_uid where id = p_room;
  select count(*) into v_active from public.imp_players where room_id = p_room and is_active;
  return jsonb_build_object('requested', true, 'yes', 1, 'needed', (v_active / 2) + 1);
end $function$
;
