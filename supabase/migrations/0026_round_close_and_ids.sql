-- 0026: a round that is followed by another one is closed, and the room payload carries each
-- player's public id so the app can offer a copy button next to it.

create or replace function public.imp_next_round(p_room uuid)
returns uuid
language plpgsql
security definer
set search_path to 'public'
as $$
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
  select * into w from public.imp_words order by random() limit 1;
  select array_agg(user_id order by random()) into v_order from public.imp_players where room_id = p_room and is_active;
  select coalesce(max(number), 0) + 1 into v_num from public.imp_rounds where room_id = p_room;
  insert into public.imp_rounds(room_id, number, phase, phase_ends_at, turn_order, imposter_id, imposter_ids)
  values (p_room, v_num, 'card', now() + interval '15 seconds', v_order, v_set[1], v_set) returning id into v_rid;
  insert into public.imp_round_secrets(round_id, word, category) values (v_rid, w.word, w.category);
  return v_rid;
end $$;

do $do$
declare d text;
begin
  select pg_get_functiondef(p.oid) into d from pg_proc p join pg_namespace n on n.oid = p.pronamespace
   where n.nspname = 'public' and p.proname = 'imp_sync';
  if d is not null and position('player_id' in d) = 0 then
    d := replace(d,
      '''user_id'', p.user_id, ''name'', coalesce(pr.display_name, ''لاعب''), ''avatar'', pr.avatar,',
      '''user_id'', p.user_id, ''name'', coalesce(pr.display_name, ''لاعب''), ''avatar'', pr.avatar,
      ''player_id'', pr.player_id,');
    execute d;
  end if;
end $do$;
