-- 0025_batch3
-- His third batch of rules:
--   * coins are a gift: the sender's balance never moves
--   * a turn is 30 seconds, the gap stays 5
--   * a custom room time is exactly the minutes he typed
--   * no vote at the end of a round: rounds repeat inside the room time, and the vote is the end
--     of the room, or an early vote the owner asks for and a majority of players approve
--   * imposter count chosen when the room is created, in his bands
--   * a friend request that is accepted puts the player in both lists

-- 1. coins are a gift -------------------------------------------------------
create or replace function public.imp_coin_send(p_users uuid[])
returns jsonb
language plpgsql
security definer
set search_path to 'public'
as $$
declare
  v_uid uuid := auth.uid();
  v_target uuid;
  v_ok uuid[] := '{}';
  v_skipped jsonb := '[]'::jsonb;
  v_n int; v_bal int;
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  perform public.imp_daily_claim();
  if p_users is null or coalesce(array_length(p_users, 1), 0) = 0 then raise exception 'nothing_to_send'; end if;
  foreach v_target in array p_users loop
    if v_target = v_uid then
      v_skipped := v_skipped || jsonb_build_array(jsonb_build_object('id', v_target, 'reason', 'self'));
    elsif not exists (select 1 from public.imp_friends where owner_id = v_uid and friend_id = v_target) then
      v_skipped := v_skipped || jsonb_build_array(jsonb_build_object('id', v_target, 'reason', 'not_friend'));
    elsif public.imp_is_blocked(v_uid, v_target) then
      v_skipped := v_skipped || jsonb_build_array(jsonb_build_object('id', v_target, 'reason', 'blocked'));
    elsif exists (select 1 from public.imp_coin_sends
                   where sender_id = v_uid and receiver_id = v_target
                     and sent_at > now() - interval '24 hours') then
      v_skipped := v_skipped || jsonb_build_array(jsonb_build_object('id', v_target, 'reason', 'wait'));
    else
      v_ok := v_ok || v_target;
    end if;
  end loop;
  v_n := coalesce(array_length(v_ok, 1), 0);
  if v_n = 0 then raise exception 'nothing_to_send'; end if;
  -- a gift: nothing leaves the sender, the receiver goes up by 20
  insert into public.imp_coin_sends(sender_id, receiver_id, amount)
    select v_uid, u, 20 from unnest(v_ok) u;
  update public.imp_profiles set balance = balance + 20 where id = any(v_ok);
  select balance into v_bal from public.imp_profiles where id = v_uid;
  return jsonb_build_object('sent', v_n, 'amount', 20, 'total', 0, 'balance', coalesce(v_bal, 0), 'skipped', v_skipped);
end $$;

create or replace function public.imp_friends_list()
returns jsonb
language plpgsql
security definer
set search_path to 'public'
as $$
declare v_uid uuid := auth.uid(); v_bal int; v_name text; v_pid text;
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  perform public.imp_daily_claim();
  select balance, display_name into v_bal, v_name from public.imp_profiles where id = v_uid;
  select player_id into v_pid from public.imp_profiles where id = v_uid;
  return jsonb_build_object(
    'me', jsonb_build_object('id', v_uid, 'name', coalesce(v_name, ''), 'balance', coalesce(v_bal, 100), 'player_id', v_pid),
    'send_amount', 20,
    'daily_amount', 100,
    'daily_available', (select coalesce(daily_claimed_on, date '2000-01-01') < (now() at time zone 'Africa/Cairo')::date
                          from public.imp_profiles where id = v_uid),
    'friends', coalesce((
      select jsonb_agg(jsonb_build_object(
        'id', f.friend_id,
        'name', coalesce(pr.display_name, 'لاعب'),
        'avatar', pr.avatar,
        'player_id', pr.player_id,
        'last_sent_at', ls.at,
        'can_send', (ls.at is null or ls.at < now() - interval '24 hours')
      ) order by coalesce(pr.display_name, ''))
      from public.imp_friends f
      left join public.imp_profiles pr on pr.id = f.friend_id
      left join lateral (select max(s.sent_at) as at from public.imp_coin_sends s
                          where s.sender_id = v_uid and s.receiver_id = f.friend_id) ls on true
      where f.owner_id = v_uid
        and not public.imp_is_blocked(v_uid, f.friend_id)), '[]'::jsonb),
    'requests', coalesce((
      select jsonb_agg(jsonb_build_object(
        'id', r.from_id,
        'name', coalesce(pr.display_name, 'لاعب'),
        'avatar', pr.avatar,
        'player_id', pr.player_id,
        'created_at', r.created_at)
        order by r.created_at desc)
      from public.imp_friend_requests r
      left join public.imp_profiles pr on pr.id = r.from_id
      where r.to_id = v_uid
        and not public.imp_is_blocked(v_uid, r.from_id)), '[]'::jsonb),
    'blocked', coalesce((
      select jsonb_agg(jsonb_build_object(
        'id', b.blocked_id,
        'name', coalesce((select display_name from public.imp_profiles where id = b.blocked_id), 'لاعب'))
        order by b.created_at desc)
      from public.imp_blocks b where b.blocker_id = v_uid), '[]'::jsonb)
  );
end $$;

-- 2. imposters by headcount, chosen when the room is made -------------------
create or replace function public.imp_imposter_limit(p_players integer)
returns integer
language sql
immutable
as $$
  select case
    when coalesce(p_players, 0) >= 16 then 5
    when p_players >= 11 then 4
    when p_players >= 6 then 2
    else 1 end
$$;

alter table public.imp_rooms drop constraint if exists imp_rooms_round_seconds_check;
alter table public.imp_rooms add constraint imp_rooms_round_seconds_check
  check (round_seconds >= 60 and round_seconds <= 7200);

alter table public.imp_rooms add column if not exists vote_requested_at timestamptz;
alter table public.imp_rooms add column if not exists vote_requested_by uuid;
alter table public.imp_early add column if not exists yes boolean not null default true;

drop function if exists public.imp_create_room(text, text, integer, text, boolean, integer);

create or replace function public.imp_create_room(p_name text, p_mode text, p_round_seconds integer,
  p_password text default null, p_is_public boolean default false, p_max_players integer default 12,
  p_imposter_count integer default 1)
returns jsonb
language plpgsql
security definer
set search_path to 'public', 'extensions'
as $$
declare
  v_uid uuid := auth.uid();
  v_room public.imp_rooms;
  v_imp int;
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  if p_mode not in ('together','remote') then raise exception 'bad_mode'; end if;
  if p_round_seconds < 60 or p_round_seconds > 7200 then raise exception 'bad_duration'; end if;
  if p_max_players < 3 or p_max_players > 20 then raise exception 'bad_max'; end if;
  v_imp := least(greatest(coalesce(p_imposter_count, 1), 1), public.imp_imposter_limit(p_max_players));
  if exists (select 1 from public.imp_players p join public.imp_rounds rd on rd.room_id = p.room_id
             where p.user_id = v_uid and rd.phase <> 'result') then
    raise exception 'already_in_game';
  end if;
  insert into public.imp_rooms(code, name, owner_id, mode, round_seconds, password_hash, is_public, max_players, imposter_count)
  values (public.imp_new_code(), coalesce(nullif(trim(p_name),''),'روم'),
          v_uid, p_mode, p_round_seconds,
          case when p_password is null or trim(p_password) = '' then null
               else crypt(p_password, gen_salt('bf')) end,
          coalesce(p_is_public, false), p_max_players, v_imp)
  returning * into v_room;
  insert into public.imp_players(room_id, user_id) values (v_room.id, v_uid);
  return jsonb_build_object('room_id', v_room.id, 'code', v_room.code, 'max_players', v_room.max_players,
                            'imposter_count', v_room.imposter_count,
                            'imposter_limit', public.imp_imposter_limit(p_max_players));
end $$;

-- 3. rounds repeat inside the room time ------------------------------------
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

create or replace function public.imp_start_round(p_room uuid)
returns jsonb
language plpgsql
security definer
set search_path to 'public'
as $$
declare v_uid uuid := auth.uid(); r public.imp_rooms; v_count int; v_rid uuid; v_num int;
begin
  select * into r from public.imp_rooms where id = p_room for update;
  if r.id is null then raise exception 'room_not_found'; end if;
  if r.owner_id <> v_uid then raise exception 'owner_only'; end if;
  if exists (select 1 from public.imp_rounds where room_id = p_room and phase <> 'result') then
    raise exception 'round_in_progress';
  end if;
  select count(*) into v_count from public.imp_players where room_id = p_room and is_active;
  if v_count < 3 then raise exception 'need_three'; end if;
  if r.status <> 'playing' or r.started_at is null then
    update public.imp_rooms set started_at = now() where id = p_room;
  end if;
  v_rid := public.imp_next_round(p_room);
  update public.imp_rooms set status = 'playing', paused_at = null, paused_by = null where id = p_room;
  update public.imp_players set last_seen = now() where room_id = p_room and user_id = v_uid;
  select number into v_num from public.imp_rounds where id = v_rid;
  return jsonb_build_object('round_id', v_rid, 'number', v_num);
end $$;

create or replace function public.imp_advance_turn(p_round uuid)
returns void
language plpgsql
security definer
set search_path to 'public'
as $$
declare
  rd public.imp_rounds;
  v_len int; v_i int; v_next uuid; v_prev uuid; v_mode text; v_gap int;
begin
  select * into rd from public.imp_rounds where id = p_round for update;
  if rd.id is null or rd.phase <> 'turns' then return; end if;
  v_prev := rd.turn_order[rd.turn_index + 1];
  select mode into v_mode from public.imp_rooms where id = rd.room_id;
  if v_mode = 'remote' and v_prev is not null
     and not exists (select 1 from public.imp_answers where round_id = rd.id and user_id = v_prev) then
    update public.imp_players set score = score - 5 where room_id = rd.room_id and user_id = v_prev;
  end if;
  v_gap := greatest(0, public.imp_rule('turn_gap_seconds'));
  v_len := coalesce(array_length(rd.turn_order, 1), 0);
  v_i := rd.turn_index + 1;
  while v_i < v_len loop
    v_next := rd.turn_order[v_i + 1];
    if exists (select 1 from public.imp_players where room_id = rd.room_id and user_id = v_next and is_active) then
      update public.imp_rounds
         set phase = case when v_gap > 0 then 'gap' else 'turns' end,
             turn_index = v_i,
             turn_ends_at = case when v_gap > 0 then null else now() + interval '30 seconds' end,
             phase_ends_at = now() + make_interval(secs => v_gap)
       where id = rd.id;
      return;
    end if;
    v_i := v_i + 1;
  end loop;
  -- everyone has spoken: the next round starts inside the same room time, no vote here
  perform public.imp_next_round(rd.room_id);
end $$;

create or replace function public.imp_tick(p_room uuid)
returns void
language plpgsql
security definer
set search_path to 'public'
as $$
declare
  r public.imp_rooms; rd public.imp_rounds;
  v_missing uuid; v_out uuid; v_pause interval; v_next uuid; v_active int; v_votes int;
begin
  select * into r from public.imp_rooms where id = p_room for update;
  if r.id is null then return; end if;
  select * into rd from public.imp_rounds where room_id = p_room and phase <> 'result' order by number desc limit 1;

  -- the game clock: when the chosen room time is spent the room goes to the vote, which is the
  -- end of the game
  if r.status = 'playing' and r.started_at is not null
     and now() >= r.started_at + make_interval(secs => r.round_seconds) then
    if rd.id is not null and rd.phase not in ('voting', 'result') then
      update public.imp_rounds set phase = 'voting', phase_ends_at = now() + interval '30 seconds',
        turn_ends_at = null where id = rd.id;
      return;
    end if;
    -- when the vote is already open the clock must not swallow the votes: fall through and count them
  end if;

  if rd.id is not null then
    if r.paused_at is null then
      select user_id into v_missing from public.imp_players
        where room_id = p_room and is_active and last_seen < now() - interval '60 seconds'
        order by last_seen limit 1;
      if v_missing is not null then
        update public.imp_rooms set paused_at = now(), paused_by = v_missing where id = p_room;
        return;
      end if;
    else
      v_out := r.paused_by;
      v_pause := now() - r.paused_at;
      if exists (select 1 from public.imp_players where room_id = p_room and user_id = v_out and last_seen > r.paused_at) then
        update public.imp_rounds set phase_ends_at = phase_ends_at + v_pause,
          turn_ends_at = case when turn_ends_at is null then null else turn_ends_at + v_pause end
          where id = rd.id;
        update public.imp_rooms set paused_at = null, paused_by = null where id = p_room;
        return;
      elsif v_pause >= interval '60 seconds' then
        update public.imp_players set is_active = false, score = score - 20 where room_id = p_room and user_id = v_out;
        update public.imp_rounds set phase_ends_at = phase_ends_at + interval '60 seconds',
          turn_ends_at = case when turn_ends_at is null then null else turn_ends_at + interval '60 seconds' end
          where id = rd.id;
        update public.imp_rooms set paused_at = null, paused_by = null where id = p_room;
        if r.owner_id = v_out then
          select user_id into v_next from public.imp_players
            where room_id = p_room and is_active and user_id <> v_out order by joined_at limit 1;
          if v_next is not null then update public.imp_rooms set owner_id = v_next where id = p_room; end if;
        end if;
        if v_out = any(rd.imposter_ids) then
          -- the imposter left: the round is void, a fresh one is drawn and the game goes on
          perform public.imp_resolve(rd.id, 'imposter_left');
          update public.imp_rooms set imposter_ids = '{}' where id = p_room;
          perform public.imp_next_round(p_room);
        else
          select count(*) into v_active from public.imp_players where room_id = p_room and is_active;
          if v_active < 3 then perform public.imp_cancel(rd.id); end if;
        end if;
      end if;
      return;
    end if;
  end if;

  if rd.phase = 'card' and now() >= rd.phase_ends_at then
    update public.imp_rounds set phase = 'turns', turn_index = 0, turn_ends_at = now() + interval '30 seconds', phase_ends_at = now() + interval '30 seconds' where id = rd.id;
    return;
  end if;
  if rd.phase = 'gap' and now() >= rd.phase_ends_at then
    update public.imp_rounds set phase = 'turns', turn_ends_at = now() + interval '30 seconds', phase_ends_at = now() + interval '30 seconds' where id = rd.id;
    return;
  end if;
  if rd.phase = 'turns' and rd.turn_ends_at is not null and now() >= rd.turn_ends_at then
    perform public.imp_advance_turn(rd.id);
    return;
  end if;
  if rd.phase = 'voting' then
    select count(*) into v_active from public.imp_players where room_id = p_room and is_active;
    select count(*) into v_votes from public.imp_votes v
      join public.imp_players pl on pl.room_id = p_room and pl.user_id = v.voter_id and pl.is_active
      where v.round_id = rd.id;
    if v_votes >= v_active then
      perform public.imp_finish_voting(rd.id);
    elsif public.imp_rule('vote_grace_enabled') = 1
          and now() >= rd.phase_ends_at + make_interval(secs => public.imp_rule('vote_grace_seconds')) then
      update public.imp_players pl set score = pl.score + public.imp_rule('no_vote_penalty')
        where pl.room_id = p_room and pl.is_active
          and not exists (select 1 from public.imp_votes v where v.round_id = rd.id and v.voter_id = pl.user_id);
      perform public.imp_finish_voting(rd.id);
    end if;
    return;
  end if;
  if rd.phase = 'guess' and now() >= rd.phase_ends_at then
    perform public.imp_resolve(rd.id, 'guess_timeout');
    return;
  end if;
end $$;

-- 4. the vote ends the room ------------------------------------------------
create or replace function public.imp_resolve(p_round uuid, p_reason text)
returns void
language plpgsql
security definer
set search_path to 'public'
as $$
declare
  rd public.imp_rounds; r public.imp_rooms; sec public.imp_round_secrets;
  p record; d int; v_delta jsonb := '[]'::jsonb; v_votes jsonb; v_wrong int;
begin
  select * into rd from public.imp_rounds where id = p_round for update;
  if rd.id is null or rd.phase = 'result' then return; end if;
  select * into r from public.imp_rooms where id = rd.room_id;
  select * into sec from public.imp_round_secrets where round_id = rd.id;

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

  select coalesce(jsonb_agg(jsonb_build_object('voter_id', voter_id, 'target_id', target_id)), '[]'::jsonb)
    into v_votes from public.imp_votes where round_id = rd.id;

  update public.imp_rounds set phase = 'result', phase_ends_at = now(), result = jsonb_build_object(
      'reason', p_reason, 'imposter_id', rd.imposter_id, 'imposter_ids', rd.imposter_ids,
      'word', sec.word, 'category', sec.category,
      'caught', coalesce(rd.caught, false),
      'guess', rd.guess, 'guess_correct', rd.guess_correct,
      'votes', v_votes, 'deltas', v_delta)
    where id = rd.id;

  -- a vote is the end of the room, so the room closes on its standings
  if p_reason in ('votes', 'guess_timeout', 'guess') then
    update public.imp_rooms set status = 'ended', paused_at = null, paused_by = null where id = rd.room_id;
  end if;
end $$;

-- 5. an early vote: only the owner asks, and it opens on a majority ----------
create or replace function public.imp_request_early(p_room uuid)
returns jsonb
language plpgsql
security definer
set search_path to 'public'
as $$
declare v_uid uuid := auth.uid(); r public.imp_rooms; rd public.imp_rounds; v_active int;
begin
  select * into r from public.imp_rooms where id = p_room for update;
  if r.id is null then raise exception 'room_not_found'; end if;
  if r.owner_id <> v_uid then raise exception 'owner_only'; end if;
  if r.status <> 'playing' then raise exception 'not_playing'; end if;
  select * into rd from public.imp_rounds where room_id = p_room and phase <> 'result' order by number desc limit 1;
  if rd.id is null or rd.phase = 'voting' then raise exception 'not_now'; end if;
  delete from public.imp_early where round_id = rd.id;
  insert into public.imp_early(round_id, user_id, yes) values (rd.id, v_uid, true) on conflict do nothing;
  update public.imp_rooms set vote_requested_at = now(), vote_requested_by = v_uid where id = p_room;
  select count(*) into v_active from public.imp_players where room_id = p_room and is_active;
  return jsonb_build_object('requested', true, 'yes', 1, 'needed', (v_active / 2) + 1);
end $$;

create or replace function public.imp_early_consent(p_room uuid, p_yes boolean)
returns jsonb
language plpgsql
security definer
set search_path to 'public'
as $$
declare
  v_uid uuid := auth.uid(); r public.imp_rooms; rd public.imp_rounds;
  v_active int; v_yes int; v_no int; v_needed int;
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  select * into r from public.imp_rooms where id = p_room for update;
  if r.id is null then raise exception 'room_not_found'; end if;
  if r.vote_requested_at is null then raise exception 'no_request'; end if;
  select * into rd from public.imp_rounds where room_id = p_room and phase <> 'result' order by number desc limit 1;
  if rd.id is null then raise exception 'no_request'; end if;
  insert into public.imp_early(round_id, user_id, yes) values (rd.id, v_uid, coalesce(p_yes, false))
  on conflict (round_id, user_id) do update set yes = excluded.yes;
  select count(*) into v_active from public.imp_players where room_id = p_room and is_active;
  select count(*) filter (where e.yes), count(*) filter (where not e.yes) into v_yes, v_no
    from public.imp_early e join public.imp_players pl
      on pl.room_id = p_room and pl.user_id = e.user_id and pl.is_active
   where e.round_id = rd.id;
  v_needed := (v_active / 2) + 1;
  if v_yes >= v_needed then
    update public.imp_rounds set phase = 'voting', phase_ends_at = now() + interval '30 seconds',
      turn_ends_at = null where id = rd.id;
    update public.imp_rooms set vote_requested_at = null, vote_requested_by = null where id = p_room;
    return jsonb_build_object('opened', true, 'yes', v_yes, 'no', v_no, 'needed', v_needed);
  end if;
  if v_no >= v_needed then
    -- refused: the owner may ask again at any later moment
    delete from public.imp_early where round_id = rd.id;
    update public.imp_rooms set vote_requested_at = null, vote_requested_by = null where id = p_room;
    return jsonb_build_object('refused', true, 'yes', v_yes, 'no', v_no, 'needed', v_needed);
  end if;
  return jsonb_build_object('opened', false, 'yes', v_yes, 'no', v_no, 'needed', v_needed);
end $$;

-- 6. the room payload carries the pending early-vote request -----------------
do $do$
declare d text;
begin
  select pg_get_functiondef(p.oid) into d
    from pg_proc p join pg_namespace n on n.oid = p.pronamespace
   where n.nspname = 'public' and p.proname = 'imp_sync';
  if d is not null and position('vote_request' in d) = 0 then
    d := replace(d,
      '''imposter_count'', r.imposter_count, ''imposter_limit'', public.imp_imposter_limit(v_active)),',
      '''imposter_count'', r.imposter_count, ''imposter_limit'', public.imp_imposter_limit(v_active),
      ''vote_request'', case when r.vote_requested_at is null then null else jsonb_build_object(
         ''by'', r.vote_requested_by,
         ''needed'', (v_active / 2) + 1,
         ''yes'', coalesce((select count(*) from public.imp_early e join public.imp_players pl
                 on pl.room_id = p_room and pl.user_id = e.user_id and pl.is_active
                 where e.round_id = rd.id and e.yes), 0),
         ''no'', coalesce((select count(*) from public.imp_early e join public.imp_players pl
                 on pl.room_id = p_room and pl.user_id = e.user_id and pl.is_active
                 where e.round_id = rd.id and not e.yes), 0),
         ''my_consent'', (select e.yes from public.imp_early e where e.round_id = rd.id and e.user_id = v_uid)
      ) end),');
    execute d;
  end if;
end $do$;

-- 7. an imposter who leaves mid-round does not end the game -----------------
create or replace function public.imp_leave_room(p_room uuid)
returns void
language plpgsql
security definer
set search_path to 'public'
as $$
declare
  v_uid uuid := auth.uid(); r public.imp_rooms; rd public.imp_rounds;
  v_next uuid; v_active int;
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
      update public.imp_rooms set imposter_ids = '{}' where id = p_room;
      select count(*) into v_active from public.imp_players where room_id = p_room and is_active;
      if v_active >= 3 then
        perform public.imp_next_round(p_room);
      else
        update public.imp_rooms set status = 'ended' where id = p_room;
      end if;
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
end $$;
