-- The early-vote decision is shown to the room for a few seconds, then it goes away.
alter table public.imp_rooms add column if not exists early_result jsonb;
alter table public.imp_rooms add column if not exists early_result_at timestamptz;

CREATE OR REPLACE FUNCTION public.imp_early_consent(p_room uuid, p_yes boolean)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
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
    update public.imp_rooms set vote_requested_at = null, vote_requested_by = null,
      early_result = jsonb_build_object('opened', true, 'by', r.vote_requested_by, 'yes', v_yes, 'no', v_no,
        'needed', v_needed,
        'consents', (select coalesce(jsonb_agg(jsonb_build_object('user_id', e.user_id, 'yes', e.yes) order by pl.joined_at), '[]'::jsonb)
                     from public.imp_early e join public.imp_players pl
                       on pl.room_id = p_room and pl.user_id = e.user_id and pl.is_active
                     where e.round_id = rd.id)),
      early_result_at = now()
     where id = p_room;
    return jsonb_build_object('opened', true, 'yes', v_yes, 'no', v_no, 'needed', v_needed);
  end if;
  if v_no >= v_needed then
    -- refused: the owner may ask again at any later moment
    update public.imp_rooms set vote_requested_at = null, vote_requested_by = null,
      early_result = jsonb_build_object('opened', false, 'by', r.vote_requested_by, 'yes', v_yes, 'no', v_no,
        'needed', v_needed,
        'consents', (select coalesce(jsonb_agg(jsonb_build_object('user_id', e.user_id, 'yes', e.yes) order by pl.joined_at), '[]'::jsonb)
                     from public.imp_early e join public.imp_players pl
                       on pl.room_id = p_room and pl.user_id = e.user_id and pl.is_active
                     where e.round_id = rd.id)),
      early_result_at = now()
     where id = p_room;
    delete from public.imp_early where round_id = rd.id;
    return jsonb_build_object('refused', true, 'yes', v_yes, 'no', v_no, 'needed', v_needed);
  end if;
  return jsonb_build_object('opened', false, 'yes', v_yes, 'no', v_no, 'needed', v_needed);
end $function$
;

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
      'player_id', pr.player_id,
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
      'ends_at_ms', case when r.started_at is null then null
                          else (extract(epoch from (r.started_at + make_interval(secs => r.round_seconds))) * 1000)::bigint end,
      'is_public', r.is_public, 'has_password', r.password_hash is not null,
      'paused', r.paused_at is not null, 'pause_by', r.paused_by,
      'leave_penalty', public.imp_rule('leave_penalty'),
      'imposter_count', r.imposter_count, 'imposter_limit', public.imp_imposter_limit(v_active),
      'vote_request', case when r.vote_requested_at is null then null else jsonb_build_object(
         'by', r.vote_requested_by,
         'needed', (v_active / 2) + 1,
         'yes', coalesce((select count(*) from public.imp_early e join public.imp_players pl
                 on pl.room_id = p_room and pl.user_id = e.user_id and pl.is_active
                 where e.round_id = rd.id and e.yes), 0),
         'no', coalesce((select count(*) from public.imp_early e join public.imp_players pl
                 on pl.room_id = p_room and pl.user_id = e.user_id and pl.is_active
                 where e.round_id = rd.id and not e.yes), 0),
         'my_consent', (select e.yes from public.imp_early e where e.round_id = rd.id and e.user_id = v_uid),
         -- every player's answer, so the owner's screen can name each one
         'consents', (select coalesce(jsonb_agg(jsonb_build_object('user_id', e.user_id, 'yes', e.yes) order by pl.joined_at), '[]'::jsonb)
                      from public.imp_early e join public.imp_players pl
                        on pl.room_id = p_room and pl.user_id = e.user_id and pl.is_active
                      where e.round_id = rd.id)
      ) end),
    -- what the room decided about an early vote, shown for a few seconds and then gone
    'early_result', case when r.early_result is null or r.early_result_at is null
                          or now() - r.early_result_at > interval '8 seconds' then null
                          else r.early_result || jsonb_build_object(
                            'at_ms', (extract(epoch from r.early_result_at) * 1000)::bigint) end,
    'players', coalesce(v_players, '[]'::jsonb),
    'me', jsonb_build_object('user_id', v_uid, 'is_owner', r.owner_id = v_uid, 'score', coalesce(v_me,0), 'balance', coalesce(v_bal,100)),
    'round', v_round,
    'phrases', (select coalesce(jsonb_agg(jsonb_build_object('id', id, 'text', text) order by id), '[]'::jsonb)
                 from public.imp_phrases
                 where moment = public.imp_moment_of(coalesce(v_round->>'phase', ''))),
    'messages', (select coalesce(jsonb_agg(jsonb_build_object('is_system', m.is_system, 'user_id', m.user_id, 'name', coalesce(pr3.display_name,'لاعب'),
                   'text', m.text, 'at', m.created_at) order by m.id), '[]'::jsonb)
                 from (select * from public.imp_messages where room_id = p_room order by id desc limit 30) m
                 left join public.imp_profiles pr3 on pr3.id = m.user_id));
end $function$
;
