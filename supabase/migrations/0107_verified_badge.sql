-- The verification mark: a small gold badge the owner puts on a player, never something a player
-- can switch on for himself. The column is the only source of truth; the app reads it in the
-- profile, the friends list and the room.
alter table public.imp_profiles
  add column if not exists is_verified boolean not null default false;

-- Only the service role may change it. The client talks to Postgres as `authenticated`, so any
-- attempt to set the column from the app - through PostgREST or through a function - stops here.
create or replace function public.imp_guard_verified()
returns trigger language plpgsql set search_path to 'public' as $f$
declare v_role text := current_setting('request.jwt.claim.role', true);
begin
  if new.is_verified is distinct from old.is_verified then
    if coalesce(v_role, '') <> 'service_role' then
      raise exception 'not_allowed';
    end if;
  end if;
  return new;
end $f$;

drop trigger if exists imp_verified_guard on public.imp_profiles;
create trigger imp_verified_guard
  before update on public.imp_profiles
  for each row execute function public.imp_guard_verified();

CREATE OR REPLACE FUNCTION public.imp_profile()
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
declare v_uid uuid := auth.uid(); v jsonb; v_pic text;
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  perform public.imp_daily_claim();
  select nullif(u.raw_user_meta_data->>'avatar_url','') into v_pic from auth.users u where u.id = v_uid;
  insert into public.imp_profiles(id, display_name, avatar)
    values (v_uid, '', v_pic) on conflict (id) do nothing;
  -- The Google picture wins when there is nothing saved, or when what is saved is
  -- not the player's own picture (a stale link from another account, for example).
  -- A picture the player picked themselves always lives in their own folder.
  if v_pic is not null then
    update public.imp_profiles set avatar = v_pic
     where id = v_uid
       and (avatar is null or avatar = '' or position(v_uid::text in avatar) = 0);
  end if;
  select jsonb_build_object('id', v_uid, 'display_name', pr.display_name, 'gender', pr.gender, 'avatar', pr.avatar,
                            'email', u.email, 'created_at', u.created_at, 'balance', pr.balance, 'player_id', pr.player_id,
                            'verified', coalesce(pr.is_verified, false))
    into v from auth.users u left join public.imp_profiles pr on pr.id = u.id where u.id = v_uid;
  return v;
end $function$

CREATE OR REPLACE FUNCTION public.imp_friends_list()
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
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
        'verified', coalesce(pr.is_verified, false),
        'last_sent_at', ls.at,
        'can_send', (ls.at is null or ls.at < now() - interval '24 hours'),
        'in_room', exists (select 1 from public.imp_players ip join public.imp_rooms ir on ir.id = ip.room_id
                            where ip.user_id = f.friend_id and ir.status in ('lobby','playing')
                              and ip.is_active and ip.last_seen > now() - interval '10 minutes'),
        'state', public.imp_player_state(f.friend_id)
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
        'created_at', r.created_at,
        'state', public.imp_player_state(r.from_id))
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
end $function$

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
      'player_id', pr.player_id, 'verified', coalesce(pr.is_verified, false),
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
end $function$
