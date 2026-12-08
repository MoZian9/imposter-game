-- A short hand-over between turns, as its own server phase. Every device sees the
-- same beat and the next player's name; the answer clock starts only after it.
-- The length is one row in imp_rules, so it changes without touching any function.

alter table public.imp_rounds drop constraint if exists imp_rounds_phase_check;
alter table public.imp_rounds add constraint imp_rounds_phase_check
  check (phase in ('card','turns','gap','voting','guess','result'));

insert into public.imp_rules(k, v) values ('turn_gap_seconds', 5) on conflict (k) do nothing;

create or replace function public.imp_advance_turn(p_round uuid) returns void
language plpgsql security definer set search_path=public as $$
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
             turn_ends_at = case when v_gap > 0 then null else now() + interval '20 seconds' end,
             phase_ends_at = now() + make_interval(secs => v_gap)
       where id = rd.id;
      return;
    end if;
    v_i := v_i + 1;
  end loop;
  update public.imp_rounds set phase = 'voting', phase_ends_at = now() + interval '30 seconds', turn_ends_at = null
    where id = rd.id;
end $$;

create or replace function public.imp_tick(p_room uuid) returns void
language plpgsql security definer set search_path=public as $$
declare
  r public.imp_rooms; rd public.imp_rounds;
  v_missing uuid; v_out uuid; v_pause interval; v_next uuid; v_active int; v_votes int;
begin
  select * into r from public.imp_rooms where id = p_room for update;
  if r.id is null then return; end if;
  select * into rd from public.imp_rounds where room_id = p_room and phase <> 'result' order by number desc limit 1;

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
    -- Voting is mandatory: the phase does not advance until every active player
    -- in the round has voted. Only the grace switch below can end it sooner, and
    -- that is one row in imp_rules, not a code change.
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

create or replace function public.imp_sync(p_room uuid) returns jsonb
language plpgsql security definer set search_path=public as $$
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
      'my_role', case when rd.imposter_id = v_uid then 'imposter' else 'player' end,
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
    if rd.imposter_id <> v_uid and rd.phase <> 'result' then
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
end $$;
