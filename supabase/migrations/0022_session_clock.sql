-- 0022_session_clock
-- The room time the owner picks is now real: it is the length of a game, and rounds repeat
-- inside it until the clock runs out. Each turn stays at 20 seconds; the number of rounds is
-- whatever fits, which is what he asked for.

alter table public.imp_rooms add column if not exists started_at timestamptz;

create or replace function public.imp_start_round(p_room uuid)
returns jsonb
language plpgsql
security definer
set search_path to 'public'
as $$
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
  -- a fresh game starts the clock; further rounds in the same game leave it running
  if r.status <> 'playing' or r.started_at is null then
    update public.imp_rooms set started_at = now() where id = p_room;
  end if;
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

  -- the game clock: when the chosen room time is spent, the round in play is settled and the
  -- room closes on its standings
  if r.status = 'playing' and r.started_at is not null
     and now() >= r.started_at + make_interval(secs => r.round_seconds) then
    if rd.id is not null and rd.phase <> 'result' then
      perform public.imp_resolve(rd.id, 'time_up');
    end if;
    update public.imp_rooms set status = 'finished', paused_at = null, paused_by = null where id = p_room;
    return;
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
        if rd.imposter_id = v_out then
          perform public.imp_resolve(rd.id, 'imposter_left');
        else
          select count(*) into v_active from public.imp_players where room_id = p_room and is_active;
          if v_active < 3 then perform public.imp_cancel(rd.id); end if;
        end if;
      end if;
      return;
    end if;
  end if;

  if rd.phase = 'card' and now() >= rd.phase_ends_at then
    update public.imp_rounds set phase = 'turns', turn_index = 0, turn_ends_at = now() + interval '20 seconds', phase_ends_at = now() + interval '20 seconds' where id = rd.id;
    return;
  end if;
  if rd.phase = 'gap' and now() >= rd.phase_ends_at then
    update public.imp_rounds set phase = 'turns', turn_ends_at = now() + interval '20 seconds', phase_ends_at = now() + interval '20 seconds' where id = rd.id;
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

-- the room payload carries the clock, so every phone counts down to the same instant
do $do$
declare d text;
begin
  select pg_get_functiondef(p.oid) into d
    from pg_proc p join pg_namespace n on n.oid = p.pronamespace
   where n.nspname = 'public' and p.proname = 'imp_sync';
  if d is not null and position('ends_at_ms' in d) = 0 then
    d := replace(d,
      '''round_seconds'', r.round_seconds, ''status'', r.status, ''owner_id'', r.owner_id,',
      '''round_seconds'', r.round_seconds, ''status'', r.status, ''owner_id'', r.owner_id,
      ''ends_at_ms'', case when r.started_at is null then null
                          else (extract(epoch from (r.started_at + make_interval(secs => r.round_seconds))) * 1000)::bigint end,');
    execute d;
  end if;
end $do$;
