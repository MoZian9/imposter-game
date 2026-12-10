-- Chat during a round: only the player whose turn it is may send (typed or ready-made line), once per
-- turn, and then the chat is closed to him until his next turn. The lobby, voting, guess and result
-- chat are unchanged. turn_seq counts every turn that starts, so a second lap of the same player
-- is a new turn even though turn_index repeats.
alter table public.imp_rounds add column if not exists turn_seq int not null default 0;
alter table public.imp_messages add column if not exists round_id uuid;
alter table public.imp_messages add column if not exists turn_seq int;

create or replace function public.imp_rounds_turn_seq() returns trigger language plpgsql as $f$
begin
  if new.turn_index is distinct from old.turn_index or (new.phase = 'turns' and old.phase <> 'turns') then
    new.turn_seq := old.turn_seq + 1;
  end if;
  return new;
end $f$;
drop trigger if exists imp_rounds_turn_seq on public.imp_rounds;
create trigger imp_rounds_turn_seq before update on public.imp_rounds
  for each row execute function public.imp_rounds_turn_seq();

-- one gate for both ways of sending: returns the round (or null in the lobby) and raises when closed
create or replace function public.imp_chat_gate(p_room uuid, p_uid uuid, out o_round uuid, out o_seq int) language plpgsql security definer set search_path to 'public' as $f$
declare rd public.imp_rounds;
begin
  select * into rd from public.imp_rounds where room_id = p_room and phase <> 'result' order by number desc limit 1;
  if rd.id is null or rd.phase not in ('card', 'turns', 'gap') then return; end if;
  if rd.phase <> 'turns' or rd.turn_order[rd.turn_index + 1] is distinct from p_uid then
    raise exception 'not_your_turn';
  end if;
  if exists (select 1 from public.imp_messages m where m.round_id = rd.id and m.turn_seq = rd.turn_seq
              and m.user_id = p_uid and not m.is_system) then
    raise exception 'already_sent_this_turn';
  end if;
  o_round := rd.id; o_seq := rd.turn_seq;
end $f$;

create or replace function public.imp_send_message(p_room uuid, p_text text) returns jsonb
language plpgsql security definer set search_path to 'public' as $f$
declare v_uid uuid := auth.uid(); r public.imp_rooms; v_text text; g record;
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  select * into r from public.imp_rooms where id = p_room;
  if r.id is null then raise exception 'room_not_found'; end if;
  if not exists (select 1 from public.imp_players where room_id = p_room and user_id = v_uid and is_active) then
    raise exception 'not_in_room';
  end if;
  if r.mode <> 'together' then raise exception 'chat_together_only'; end if;
  v_text := btrim(coalesce(p_text, ''));
  if v_text = '' then raise exception 'empty_message'; end if;
  select * into g from public.imp_chat_gate(p_room, v_uid);
  insert into public.imp_messages(room_id, user_id, text, round_id, turn_seq) values (p_room, v_uid, v_text, g.o_round, g.o_seq);
  return jsonb_build_object('ok', true);
end $f$;

create or replace function public.imp_send_phrase(p_room uuid, p_phrase_id bigint) returns jsonb
language plpgsql security definer set search_path to 'public' as $f$
declare v_uid uuid := auth.uid(); v_text text; v_moment text; v_phase text; g record;
begin
  if not exists (select 1 from public.imp_players where room_id = p_room and user_id = v_uid) then
    raise exception 'not_in_room';
  end if;
  select p.text, p.moment into v_text, v_moment from public.imp_phrases p where p.id = p_phrase_id;
  if v_text is null then raise exception 'bad_phrase'; end if;
  select coalesce(r.phase, '') into v_phase from public.imp_rounds r
   where r.room_id = p_room and r.phase <> 'result' order by r.number desc limit 1;
  if v_moment <> public.imp_moment_of(coalesce(v_phase, '')) then raise exception 'bad_phrase'; end if;
  select * into g from public.imp_chat_gate(p_room, v_uid);
  insert into public.imp_messages(room_id, user_id, text, is_phrase, round_id, turn_seq)
  values (p_room, v_uid, v_text, true, g.o_round, g.o_seq);
  return jsonb_build_object('ok', true);
end $f$;

CREATE OR REPLACE FUNCTION public.imp_submit_answer(p_room uuid, p_text text)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
declare v_uid uuid := auth.uid(); rd public.imp_rounds; v_text text := trim(coalesce(p_text,''));
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  select * into rd from public.imp_rounds where room_id = p_room and phase <> 'result' order by number desc limit 1 for update;
  if rd.id is null or rd.phase <> 'turns' then raise exception 'not_turn_phase'; end if;
  if rd.turn_order[rd.turn_index + 1] is distinct from v_uid then raise exception 'not_your_turn'; end if;
  if char_length(v_text) < 1 then raise exception 'empty'; end if;
  -- no length rule and no sentence rule: the only limit is one send per turn, checked below
  if public.imp_bad(v_text) then raise exception 'bad_word'; end if;
  if exists (select 1 from public.imp_messages m where m.round_id = rd.id and m.turn_seq = rd.turn_seq
              and m.user_id = v_uid and not m.is_system) then
    raise exception 'already_sent_this_turn';
  end if;
  insert into public.imp_answers(round_id, user_id, turn_index, text) values (rd.id, v_uid, rd.turn_index, v_text);
  -- what he wrote on his turn also stays in the room's chat, so the whole round can be read back
  insert into public.imp_messages(room_id, user_id, text, is_answer, round_id, turn_seq)
  values (p_room, v_uid, v_text, true, rd.id, rd.turn_seq);
  perform public.imp_advance_turn(rd.id);
  return jsonb_build_object('ok', true, 'advanced', true);
end $function$;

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
      'my_sent_this_turn', exists (select 1 from public.imp_messages m
                            where m.round_id = rd.id and m.turn_seq = rd.turn_seq and m.user_id = v_uid and not m.is_system),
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
                 from (select * from public.imp_messages where room_id = p_room
                        -- a ready-made line is on screen for five seconds and then it is gone
                        and (not is_phrase or created_at > now() - interval '5 seconds')
                        order by id) m
                 left join public.imp_profiles pr3 on pr3.id = m.user_id));
end $function$;
