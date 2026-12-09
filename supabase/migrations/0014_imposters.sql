-- 0014: more than one imposter, chosen by the room owner and enforced here.
--
-- Rules the owner asked for: the control only matters from 5 players up, the allowed counts are
-- 1-2 at 5-9 players, 1-3 at 10-15, 1-4 at 16-19 and 1-5 at 20, and the set of imposters stays the
-- same across word rounds until they have all been caught (his choice: each vote removes one and
-- the game continues with the rest).

alter table public.imp_rooms add column if not exists imposter_count int not null default 1;
alter table public.imp_rooms add column if not exists imposter_ids uuid[];
alter table public.imp_rounds add column if not exists imposter_ids uuid[];
alter table public.imp_rounds add column if not exists caught_id uuid;

update public.imp_rounds set imposter_ids = array[imposter_id]
  where imposter_ids is null and imposter_id is not null;

create or replace function public.imp_imposter_limit(p_players int) returns int
language sql immutable as $$
  select case
    when coalesce(p_players, 0) >= 20 then 5
    when p_players >= 16 then 4
    when p_players >= 10 then 3
    when p_players >= 5 then 2
    else 1 end
$$;

create or replace function public.imp_set_imposters(p_room uuid, p_count int)
returns jsonb language plpgsql security definer set search_path=public as $$
declare v_uid uuid := auth.uid(); r public.imp_rooms; v_active int; v_limit int; v_final int;
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  select * into r from public.imp_rooms where id = p_room for update;
  if r.id is null then raise exception 'room_not_found'; end if;
  if r.owner_id <> v_uid then raise exception 'owner_only'; end if;
  if r.status <> 'lobby' then raise exception 'already_started'; end if;
  select count(*) into v_active from public.imp_players where room_id = p_room and is_active;
  v_limit := public.imp_imposter_limit(v_active);
  v_final := least(greatest(coalesce(p_count, 1), 1), v_limit);
  update public.imp_rooms set imposter_count = v_final where id = p_room;
  return jsonb_build_object('imposter_count', v_final, 'imposter_limit', v_limit);
end $$;

CREATE OR REPLACE FUNCTION public.imp_start_round(p_room uuid)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
declare
  v_uid uuid := auth.uid(); r public.imp_rooms; v_count int; v_imposter uuid; v_set uuid[]; v_need int;
  w public.imp_words; v_order uuid[]; v_num int; v_rid uuid;
begin
  select * into r from public.imp_rooms where id = p_room for update;
  if r.id is null then raise exception 'room_not_found'; end if;
  if r.owner_id <> v_uid then raise exception 'owner_only'; end if;
  if exists (select 1 from public.imp_rounds where room_id = p_room and phase <> 'result') then
    raise exception 'round_in_progress';
  end if;
  select count(*) into v_count from public.imp_players where room_id = p_room and is_active;
  if v_count < 3 then raise exception 'need_three'; end if;
  -- The imposters stay the same until they are all caught; a fresh set is drawn only when none are left.
  select coalesce(array_agg(u), '{}') into v_set from unnest(coalesce(r.imposter_ids, '{}')) u
    join public.imp_players pl on pl.room_id = p_room and pl.user_id = u and pl.is_active;
  v_need := least(greatest(coalesce(r.imposter_count, 1), 1), public.imp_imposter_limit(v_count));
  if coalesce(array_length(v_set, 1), 0) = 0 then
    select array_agg(user_id) into v_set from (
      select user_id from public.imp_players where room_id = p_room and is_active order by random() limit v_need) z;
  elsif coalesce(array_length(v_set, 1), 0) > v_need then
    v_set := v_set[1:v_need];
  end if;
  v_imposter := v_set[1];
  update public.imp_rooms set imposter_ids = v_set, imposter_count = v_need where id = p_room;
  select * into w from public.imp_words order by random() limit 1;
  select array_agg(user_id order by random()) into v_order from public.imp_players where room_id = p_room and is_active;
  select coalesce(max(number), 0) + 1 into v_num from public.imp_rounds where room_id = p_room;
  insert into public.imp_rounds(room_id, number, phase, phase_ends_at, turn_order, imposter_id, imposter_ids)
  values (p_room, v_num, 'card', now() + interval '15 seconds', v_order, v_imposter, v_set) returning id into v_rid;
  insert into public.imp_round_secrets(round_id, word, category) values (v_rid, w.word, w.category);
  update public.imp_rooms set status = 'playing', paused_at = null, paused_by = null where id = p_room;
  update public.imp_players set last_seen = now() where room_id = p_room and user_id = v_uid;
  return jsonb_build_object('round_id', v_rid, 'number', v_num);
end $function$;;

CREATE OR REPLACE FUNCTION public.imp_finish_voting(p_round uuid)
 RETURNS void
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
declare
  rd public.imp_rounds; v_top uuid; v_topn int; v_ties int;
begin
  select * into rd from public.imp_rounds where id = p_round for update;
  if rd.id is null or rd.phase <> 'voting' then return; end if;
  select max(n) into v_topn from (
    select count(*) n from public.imp_votes v
    join public.imp_players p on p.room_id = rd.room_id and p.user_id = v.voter_id and p.is_active
    where v.round_id = rd.id and not (v.voter_id = any(rd.imposter_ids)) group by v.target_id) x;
  if v_topn is null then
    update public.imp_rounds set caught = false where id = rd.id;
    perform public.imp_resolve(rd.id, 'votes');
    return;
  end if;
  select target_id into v_top from public.imp_votes where round_id = rd.id and not (voter_id = any(rd.imposter_ids))
    group by target_id having count(*) = v_topn limit 1;
  select count(*) into v_ties from (
    select target_id from public.imp_votes where round_id = rd.id and not (voter_id = any(rd.imposter_ids))
    group by target_id having count(*) = v_topn) y;
  update public.imp_rounds set caught = (v_top = any(rd.imposter_ids) and v_ties = 1),
    caught_id = case when (v_top = any(rd.imposter_ids) and v_ties = 1) then v_top else null end where id = rd.id;
  if v_top = any(rd.imposter_ids) and v_ties = 1 then
    update public.imp_rounds set phase = 'guess', phase_ends_at = now() + interval '20 seconds' where id = rd.id;
  else
    perform public.imp_resolve(rd.id, 'votes');
  end if;
end $function$;;

CREATE OR REPLACE FUNCTION public.imp_resolve(p_round uuid, p_reason text)
 RETURNS void
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
declare
  rd public.imp_rounds; r public.imp_rooms; sec public.imp_round_secrets;
  p record; d int; v_delta jsonb := '[]'::jsonb; v_votes jsonb; v_wrong int;
begin
  select * into rd from public.imp_rounds where id = p_round for update;
  if rd.id is null or rd.phase = 'result' then return; end if;
  select * into r from public.imp_rooms where id = rd.room_id;
  select * into sec from public.imp_round_secrets where round_id = rd.id;

  if p_reason = 'imposter_left' then
    for p in select user_id from public.imp_players where room_id = rd.room_id and is_active loop
      d := case when p.user_id = any(rd.imposter_ids) then -20 else 20 end;
      update public.imp_players set score = score + d where room_id = rd.room_id and user_id = p.user_id;
      v_delta := v_delta || jsonb_build_object('user_id', p.user_id, 'delta', d);
    end loop;
    update public.imp_rounds set caught = true where id = rd.id;
  else
    select count(*) into v_wrong from public.imp_votes v
      join public.imp_players pl on pl.room_id = rd.room_id and pl.user_id = v.voter_id and pl.is_active
      where v.round_id = rd.id and not (v.voter_id = any(rd.imposter_ids)) and not (v.target_id = any(rd.imposter_ids));
    for p in select user_id from public.imp_players where room_id = rd.room_id and is_active loop
      if p.user_id = any(rd.imposter_ids) then
        if coalesce(rd.caught, false) then
          d := case when coalesce(rd.guess_correct, false)
                    then public.imp_rule('imposter_correct_guess_points') else -20 end;
        else
          d := 20 * v_wrong;
        end if;
      else
        if exists (select 1 from public.imp_votes where round_id = rd.id and voter_id = p.user_id) then
          d := case when (select target_id from public.imp_votes where round_id = rd.id and voter_id = p.user_id) = any(rd.imposter_ids)
                    then 20 else -20 end;
        else
          d := 0;
        end if;
      end if;
      update public.imp_players set score = score + d where room_id = rd.room_id and user_id = p.user_id;
      v_delta := v_delta || jsonb_build_object('user_id', p.user_id, 'delta', d);
    end loop;
  end if;

  if coalesce(rd.caught, false) and rd.caught_id is not null then
    update public.imp_rooms set imposter_ids = array_remove(imposter_ids, rd.caught_id) where id = rd.room_id;
  end if;

  select coalesce(jsonb_agg(jsonb_build_object('voter_id', voter_id, 'target_id', target_id)), '[]'::jsonb)
    into v_votes from public.imp_votes where round_id = rd.id;

  update public.imp_rounds set phase = 'result', phase_ends_at = now(), result = jsonb_build_object(
      'reason', p_reason, 'imposter_id', rd.imposter_id, 'imposter_ids', rd.imposter_ids,
      'word', sec.word, 'category', sec.category,
      'caught', coalesce(rd.caught, false),
      'guess', rd.guess, 'guess_correct', rd.guess_correct,
      'votes', v_votes, 'deltas', v_delta)
    where id = rd.id;
end $function$;;

CREATE OR REPLACE FUNCTION public.imp_sync(p_room uuid)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
declare
  v_uid uuid := auth.uid(); r public.imp_rooms; rd public.imp_rounds;
  v_players jsonb; v_round jsonb := null; v_active int; v_me int; v_bal int;
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  if not exists (select 1 from public.imp_players where room_id = p_room and user_id = v_uid) then
    raise exception 'not_in_room';
  end if;
  update public.imp_players set last_seen = now(), is_active = true where room_id = p_room and user_id = v_uid;
  perform public.imp_tick(p_room);
  select * into r from public.imp_rooms where id = p_room;
  select count(*) into v_active from public.imp_players where room_id = p_room and is_active;

  select jsonb_agg(jsonb_build_object(
      'user_id', p.user_id, 'name', coalesce(pr.display_name, 'لاعب'), 'avatar', pr.avatar,
      'gender', pr.gender, 'score', p.score, 'is_active', p.is_active,
      'is_owner', p.user_id = r.owner_id, 'is_me', p.user_id = v_uid,
      'online', p.last_seen > now() - interval '60 seconds') order by p.joined_at)
    into v_players
    from public.imp_players p left join public.imp_profiles pr on pr.id = p.user_id
    where p.room_id = p_room;

  select * into rd from public.imp_rounds where room_id = p_room order by number desc limit 1;
  if rd.id is not null then
    v_round := jsonb_build_object(
      'id', rd.id, 'number', rd.number, 'phase', rd.phase,
      'phase_ends_at', rd.phase_ends_at, 'turn_index', rd.turn_index, 'turn_ends_at', rd.turn_ends_at,
      'phase_ends_at_ms', (extract(epoch from rd.phase_ends_at) * 1000)::bigint,
      'turn_ends_at_ms', (extract(epoch from rd.turn_ends_at) * 1000)::bigint,
      'my_role', case when v_uid = any(rd.imposter_ids) then 'imposter' else 'player' end,
      'imposter_count', least(r.imposter_count, public.imp_imposter_limit(v_active)),
      'imposter_limit', public.imp_imposter_limit(v_active),
      'current_turn_user_id', case when rd.phase in ('turns','gap') then rd.turn_order[rd.turn_index + 1] else null end,
      'next_turn_user_id', case when rd.phase = 'gap' then rd.turn_order[rd.turn_index + 1] else null end,
      'gap_seconds', public.imp_rule('turn_gap_seconds'),
      'turn_order', (select coalesce(jsonb_agg(jsonb_build_object('user_id', t.u, 'name', coalesce(pr2.display_name,'لاعب'),
                        'avatar', pr2.avatar) order by t.ord), '[]'::jsonb)
                     from unnest(rd.turn_order) with ordinality as t(u, ord)
                     left join public.imp_profiles pr2 on pr2.id = t.u),
      'answers', (select coalesce(jsonb_agg(jsonb_build_object('user_id', a.user_id, 'text', a.text) order by a.created_at), '[]'::jsonb)
                  from public.imp_answers a where a.round_id = rd.id),
      'my_vote', (select target_id from public.imp_votes where round_id = rd.id and voter_id = v_uid),
      'voted_count', (select count(*) from public.imp_votes where round_id = rd.id),
      'early_count', (select count(*) from public.imp_early where round_id = rd.id),
      'early_needed', (v_active / 2) + 1,
      'i_requested_early', exists (select 1 from public.imp_early where round_id = rd.id and user_id = v_uid),
      'result', rd.result);
    if not (v_uid = any(rd.imposter_ids)) and rd.phase <> 'result' then
      v_round := v_round || jsonb_build_object('word', (select word from public.imp_round_secrets where round_id = rd.id));
    end if;
    if r.hint_category then
      v_round := v_round || jsonb_build_object('category', (select category from public.imp_round_secrets where round_id = rd.id));
    end if;
  end if;

  select score into v_me from public.imp_players where room_id = p_room and user_id = v_uid;
  select balance into v_bal from public.imp_profiles where id = v_uid;

  return jsonb_build_object(
    'server_now', now(),
    'server_now_ms', (extract(epoch from now()) * 1000)::bigint,
    'room', jsonb_build_object('id', r.id, 'code', r.code, 'name', r.name, 'mode', r.mode,
      'round_seconds', r.round_seconds, 'status', r.status, 'owner_id', r.owner_id,
      'is_public', r.is_public, 'has_password', r.password_hash is not null,
      'paused', r.paused_at is not null, 'pause_by', r.paused_by),
    'players', coalesce(v_players, '[]'::jsonb),
    'me', jsonb_build_object('user_id', v_uid, 'is_owner', r.owner_id = v_uid, 'score', coalesce(v_me,0), 'balance', coalesce(v_bal,100)),
    'round', v_round,
    'phrases', (select coalesce(jsonb_agg(jsonb_build_object('id', id, 'text', text) order by id), '[]'::jsonb)
                 from public.imp_phrases
                 where moment = public.imp_moment_of(coalesce(v_round->>'phase', ''))),
    'messages', (select coalesce(jsonb_agg(jsonb_build_object('user_id', m.user_id, 'name', coalesce(pr3.display_name,'لاعب'),
                   'text', m.text, 'at', m.created_at) order by m.id), '[]'::jsonb)
                 from (select * from public.imp_messages where room_id = p_room order by id desc limit 30) m
                 left join public.imp_profiles pr3 on pr3.id = m.user_id));
end $function$;;

CREATE OR REPLACE FUNCTION public.imp_leave_room(p_room uuid)
 RETURNS void
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
declare
  v_uid uuid := auth.uid();
  r public.imp_rooms;
  rd public.imp_rounds;
  v_next uuid;
  v_active int;
begin
  select * into r from public.imp_rooms where id = p_room for update;
  if r.id is null then return; end if;
  select * into rd from public.imp_rounds where room_id = p_room and phase <> 'result' order by number desc limit 1;
  update public.imp_players set is_active = false where room_id = p_room and user_id = v_uid;
  if rd.id is not null then
    update public.imp_players set score = score - 20 where room_id = p_room and user_id = v_uid;
    if r.owner_id = v_uid then
      select user_id into v_next from public.imp_players
        where room_id = p_room and is_active and user_id <> v_uid order by joined_at limit 1;
      if v_next is not null then update public.imp_rooms set owner_id = v_next where id = p_room; end if;
    end if;
    if v_uid = any(rd.imposter_ids) then
      perform public.imp_resolve(rd.id, 'imposter_left');
    else
      select count(*) into v_active from public.imp_players where room_id = p_room and is_active;
      if v_active < 3 then perform public.imp_cancel(rd.id); end if;
    end if;
  elsif r.owner_id = v_uid then
    select user_id into v_next from public.imp_players
      where room_id = p_room and is_active and user_id <> v_uid order by joined_at limit 1;
    if v_next is not null then update public.imp_rooms set owner_id = v_next where id = p_room;
    else update public.imp_rooms set status = 'ended' where id = p_room; end if;
  end if;
end $function$;;
