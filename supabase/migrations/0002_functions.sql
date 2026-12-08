-- All game rules live here, on the server. Clients only call these functions.

create or replace function public.imp_norm(p text) returns text
language sql immutable as $$
  select regexp_replace(
           translate(lower(coalesce(p,'')), 'أإآاةىئؤًٌٍَُِّْـ', 'ااااهييوي'),
         '\s+', '', 'g');
$$;

create or replace function public.imp_bad(p text) returns boolean
language sql stable security definer set search_path=public as $$
  select exists (
    select 1 from public.imp_blocked b
    where public.imp_norm(p) like '%' || public.imp_norm(b.word) || '%'
  );
$$;

create or replace function public.imp_new_code() returns text
language plpgsql security definer set search_path=public as $$
declare letters text := 'ABCDEFGHJKLMNPQRSTUVWXYZ'; c text; i int;
begin
  loop
    c := '';
    for i in 1..4 loop
      c := c || substr(letters, 1 + floor(random()*length(letters))::int, 1);
    end loop;
    exit when not exists (select 1 from public.imp_rooms where code = c and status <> 'ended');
  end loop;
  return c;
end $$;

create or replace function public.imp_profile_upsert(p_name text, p_gender text default null, p_avatar text default null)
returns jsonb language plpgsql security definer set search_path=public as $$
declare v_uid uuid := auth.uid(); v_name text := trim(coalesce(p_name,''));
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  if char_length(v_name) < 2 or char_length(v_name) > 24 then raise exception 'bad_name'; end if;
  insert into public.imp_profiles(id, display_name, gender, avatar)
  values (v_uid, v_name, p_gender, p_avatar)
  on conflict (id) do update set display_name = excluded.display_name,
     gender = coalesce(excluded.gender, public.imp_profiles.gender),
     avatar = coalesce(excluded.avatar, public.imp_profiles.avatar);
  return jsonb_build_object('id', v_uid, 'display_name', v_name);
end $$;

create or replace function public.imp_profile() returns jsonb
language plpgsql security definer set search_path=public as $$
declare v_uid uuid := auth.uid(); v jsonb;
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  select jsonb_build_object('id', v_uid, 'display_name', pr.display_name, 'gender', pr.gender, 'avatar', pr.avatar,
                            'email', u.email, 'created_at', u.created_at)
    into v from auth.users u left join public.imp_profiles pr on pr.id = u.id where u.id = v_uid;
  return v;
end $$;

create or replace function public.imp_create_room(p_name text, p_mode text, p_round_seconds int,
  p_password text default null, p_is_public boolean default false)
returns jsonb language plpgsql security definer set search_path=public, extensions as $$
declare
  v_uid uuid := auth.uid();
  v_room public.imp_rooms;
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  if p_mode not in ('together','remote') then raise exception 'bad_mode'; end if;
  if p_round_seconds < 300 or p_round_seconds > 7200 then raise exception 'bad_duration'; end if;
  if exists (select 1 from public.imp_players p join public.imp_rounds rd on rd.room_id = p.room_id
             where p.user_id = v_uid and rd.phase <> 'result') then
    raise exception 'already_in_game';
  end if;
  insert into public.imp_rooms(code, name, owner_id, mode, round_seconds, password_hash, is_public)
  values (public.imp_new_code(), coalesce(nullif(trim(p_name),''),'روم'),
          v_uid, p_mode, p_round_seconds,
          case when p_password is null or trim(p_password) = '' then null
               else crypt(p_password, gen_salt('bf')) end,
          coalesce(p_is_public, false))
  returning * into v_room;
  insert into public.imp_players(room_id, user_id) values (v_room.id, v_uid);
  return jsonb_build_object('room_id', v_room.id, 'code', v_room.code);
end $$;

create or replace function public.imp_join_room(p_code text, p_password text default null)
returns jsonb language plpgsql security definer set search_path=public, extensions as $$
declare
  v_uid uuid := auth.uid();
  v_room public.imp_rooms;
  v_count int;
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  select * into v_room from public.imp_rooms
    where code = upper(trim(coalesce(p_code,''))) and status <> 'ended'
    order by created_at desc limit 1;
  if v_room.id is null then raise exception 'room_not_found'; end if;
  if v_room.status = 'lobby' and coalesce(public.imp_room_last_active(v_room.id) < now() - interval '15 minutes', true) then
    update public.imp_rooms set status = 'ended' where id = v_room.id;
    raise exception 'room_expired';
  end if;
  if v_room.password_hash is not null then
    if p_password is null or crypt(p_password, v_room.password_hash) <> v_room.password_hash then
      raise exception 'wrong_password';
    end if;
  end if;
  select count(*) into v_count from public.imp_players where room_id = v_room.id;
  if v_count >= 12 and not exists (select 1 from public.imp_players where room_id = v_room.id and user_id = v_uid) then
    raise exception 'room_full';
  end if;
  insert into public.imp_players(room_id, user_id, is_active, last_seen)
  values (v_room.id, v_uid, true, now())
  on conflict (room_id, user_id) do update set is_active = true, last_seen = now();
  return jsonb_build_object('room_id', v_room.id, 'code', v_room.code);
end $$;

create or replace function public.imp_public_rooms() returns jsonb
language plpgsql security definer set search_path=public as $$
begin
  if auth.uid() is null then raise exception 'not_authenticated'; end if;
  return coalesce((
    select jsonb_agg(jsonb_build_object(
      'id', r.id, 'code', r.code, 'name', r.name, 'mode', r.mode, 'status', r.status,
      'round_seconds', r.round_seconds, 'has_password', r.password_hash is not null,
      'players', (select count(*) from public.imp_players p where p.room_id = r.id),
      'owner', coalesce((select display_name from public.imp_profiles where id = r.owner_id), 'لاعب'))
      order by r.created_at desc)
    from (select * from public.imp_rooms where is_public and status <> 'ended' order by created_at desc limit 30) r
  ), '[]'::jsonb);
end $$;

create or replace function public.imp_leave_room(p_room uuid) returns void
language plpgsql security definer set search_path=public as $$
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
    if rd.imposter_id = v_uid then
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
end $$;

create or replace function public.imp_advance_turn(p_round uuid) returns void
language plpgsql security definer set search_path=public as $$
declare
  rd public.imp_rounds;
  v_len int; v_i int; v_next uuid; v_prev uuid; v_mode text;
begin
  select * into rd from public.imp_rounds where id = p_round for update;
  if rd.id is null or rd.phase <> 'turns' then return; end if;
  v_prev := rd.turn_order[rd.turn_index + 1];
  select mode into v_mode from public.imp_rooms where id = rd.room_id;
  if v_mode = 'remote' and v_prev is not null
     and not exists (select 1 from public.imp_answers where round_id = rd.id and user_id = v_prev) then
    update public.imp_players set score = score - 5 where room_id = rd.room_id and user_id = v_prev;
  end if;
  v_len := coalesce(array_length(rd.turn_order, 1), 0);
  v_i := rd.turn_index + 1;
  while v_i < v_len loop
    v_next := rd.turn_order[v_i + 1];
    if exists (select 1 from public.imp_players where room_id = rd.room_id and user_id = v_next and is_active) then
      update public.imp_rounds set turn_index = v_i, turn_ends_at = now() + interval '20 seconds' where id = rd.id;
      return;
    end if;
    v_i := v_i + 1;
  end loop;
  update public.imp_rounds set phase = 'voting', phase_ends_at = now() + interval '30 seconds', turn_ends_at = null
    where id = rd.id;
end $$;

create or replace function public.imp_finish_voting(p_round uuid) returns void
language plpgsql security definer set search_path=public as $$
declare
  rd public.imp_rounds; v_top uuid; v_topn int; v_ties int;
begin
  select * into rd from public.imp_rounds where id = p_round for update;
  if rd.id is null or rd.phase <> 'voting' then return; end if;
  select max(n) into v_topn from (
    select count(*) n from public.imp_votes v
    join public.imp_players p on p.room_id = rd.room_id and p.user_id = v.voter_id and p.is_active
    where v.round_id = rd.id and v.voter_id <> rd.imposter_id group by v.target_id) x;
  if v_topn is null then
    update public.imp_rounds set caught = false where id = rd.id;
    perform public.imp_resolve(rd.id, 'votes');
    return;
  end if;
  select target_id into v_top from public.imp_votes where round_id = rd.id and voter_id <> rd.imposter_id
    group by target_id having count(*) = v_topn limit 1;
  select count(*) into v_ties from (
    select target_id from public.imp_votes where round_id = rd.id and voter_id <> rd.imposter_id
    group by target_id having count(*) = v_topn) y;
  update public.imp_rounds set caught = (v_top = rd.imposter_id and v_ties = 1) where id = rd.id;
  if v_top = rd.imposter_id and v_ties = 1 then
    update public.imp_rounds set phase = 'guess', phase_ends_at = now() + interval '20 seconds' where id = rd.id;
  else
    perform public.imp_resolve(rd.id, 'votes');
  end if;
end $$;

create or replace function public.imp_resolve(p_round uuid, p_reason text) returns void
language plpgsql security definer set search_path=public as $$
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
      d := case when p.user_id = rd.imposter_id then -20 else 20 end;
      update public.imp_players set score = score + d where room_id = rd.room_id and user_id = p.user_id;
      v_delta := v_delta || jsonb_build_object('user_id', p.user_id, 'delta', d);
    end loop;
    update public.imp_rounds set caught = true where id = rd.id;
  else
    select count(*) into v_wrong from public.imp_votes v
      join public.imp_players pl on pl.room_id = rd.room_id and pl.user_id = v.voter_id and pl.is_active
      where v.round_id = rd.id and v.voter_id <> rd.imposter_id and v.target_id <> rd.imposter_id;
    for p in select user_id from public.imp_players where room_id = rd.room_id and is_active loop
      if p.user_id = rd.imposter_id then
        if coalesce(rd.caught, false) then
          d := case when coalesce(rd.guess_correct, false)
                    then public.imp_rule('imposter_correct_guess_points') else -20 end;
        else
          d := 20 * v_wrong;
        end if;
      else
        if exists (select 1 from public.imp_votes where round_id = rd.id and voter_id = p.user_id) then
          d := case when (select target_id from public.imp_votes where round_id = rd.id and voter_id = p.user_id) = rd.imposter_id
                    then 20 else -20 end;
        else
          d := 0;
        end if;
      end if;
      update public.imp_players set score = score + d where room_id = rd.room_id and user_id = p.user_id;
      v_delta := v_delta || jsonb_build_object('user_id', p.user_id, 'delta', d);
    end loop;
  end if;

  select coalesce(jsonb_agg(jsonb_build_object('voter_id', voter_id, 'target_id', target_id)), '[]'::jsonb)
    into v_votes from public.imp_votes where round_id = rd.id;

  update public.imp_rounds set phase = 'result', phase_ends_at = now(), result = jsonb_build_object(
      'reason', p_reason, 'imposter_id', rd.imposter_id,
      'word', sec.word, 'category', sec.category,
      'caught', coalesce(rd.caught, false),
      'guess', rd.guess, 'guess_correct', rd.guess_correct,
      'votes', v_votes, 'deltas', v_delta)
    where id = rd.id;
end $$;

create or replace function public.imp_cancel(p_round uuid) returns void
language plpgsql security definer set search_path=public as $$
declare rd public.imp_rounds; sec public.imp_round_secrets;
begin
  select * into rd from public.imp_rounds where id = p_round for update;
  if rd.id is null or rd.phase = 'result' then return; end if;
  select * into sec from public.imp_round_secrets where round_id = rd.id;
  update public.imp_rounds set phase = 'result', phase_ends_at = now(),
    result = jsonb_build_object('reason','cancelled','cancelled',true,'imposter_id', rd.imposter_id,
      'word', sec.word, 'category', sec.category, 'votes','[]'::jsonb, 'deltas','[]'::jsonb)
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
    update public.imp_rounds set phase = 'turns', turn_index = 0, turn_ends_at = now() + interval '20 seconds' where id = rd.id;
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

create or replace function public.imp_start_round(p_room uuid) returns jsonb
language plpgsql security definer set search_path=public as $$
declare
  v_uid uuid := auth.uid(); r public.imp_rooms; v_count int; v_imposter uuid;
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
  select user_id into v_imposter from public.imp_players where room_id = p_room and is_active order by random() limit 1;
  select * into w from public.imp_words order by random() limit 1;
  select array_agg(user_id order by random()) into v_order from public.imp_players where room_id = p_room and is_active;
  select coalesce(max(number), 0) + 1 into v_num from public.imp_rounds where room_id = p_room;
  insert into public.imp_rounds(room_id, number, phase, phase_ends_at, turn_order, imposter_id)
  values (p_room, v_num, 'card', now() + interval '15 seconds', v_order, v_imposter) returning id into v_rid;
  insert into public.imp_round_secrets(round_id, word, category) values (v_rid, w.word, w.category);
  update public.imp_rooms set status = 'playing', paused_at = null, paused_by = null where id = p_room;
  update public.imp_players set last_seen = now() where room_id = p_room and user_id = v_uid;
  return jsonb_build_object('round_id', v_rid, 'number', v_num);
end $$;

create or replace function public.imp_submit_answer(p_room uuid, p_text text) returns jsonb
language plpgsql security definer set search_path=public as $$
declare v_uid uuid := auth.uid(); rd public.imp_rounds; v_text text := trim(coalesce(p_text,''));
begin
  select * into rd from public.imp_rounds where room_id = p_room and phase <> 'result' order by number desc limit 1;
  if rd.id is null or rd.phase <> 'turns' then raise exception 'not_turn_phase'; end if;
  if rd.turn_order[rd.turn_index + 1] is distinct from v_uid then raise exception 'not_your_turn'; end if;
  if char_length(v_text) < 1 then raise exception 'empty'; end if;
  if char_length(v_text) > 80 then raise exception 'too_long'; end if;
  if public.imp_bad(v_text) then raise exception 'bad_word'; end if;
  insert into public.imp_answers(round_id, user_id, turn_index, text) values (rd.id, v_uid, rd.turn_index, v_text)
  on conflict (round_id, user_id) do update set text = excluded.text, turn_index = excluded.turn_index;
  perform public.imp_advance_turn(rd.id);
  return jsonb_build_object('ok', true);
end $$;

create or replace function public.imp_request_early(p_room uuid) returns jsonb
language plpgsql security definer set search_path=public as $$
declare v_uid uuid := auth.uid(); rd public.imp_rounds; v_active int; v_req int;
begin
  select * into rd from public.imp_rounds where room_id = p_room and phase <> 'result' order by number desc limit 1;
  if rd.id is null or rd.phase <> 'turns' then raise exception 'not_turn_phase'; end if;
  insert into public.imp_early(round_id, user_id) values (rd.id, v_uid) on conflict do nothing;
  select count(*) into v_active from public.imp_players where room_id = p_room and is_active;
  select count(*) into v_req from public.imp_early where round_id = rd.id;
  if v_req >= (v_active / 2) + 1 then
    update public.imp_rounds set phase = 'voting', phase_ends_at = now() + interval '30 seconds', turn_ends_at = null
      where id = rd.id;
  end if;
  return jsonb_build_object('requested', v_req, 'needed', (v_active / 2) + 1);
end $$;

create or replace function public.imp_cast_vote(p_room uuid, p_target uuid) returns jsonb
language plpgsql security definer set search_path=public as $$
declare v_uid uuid := auth.uid(); rd public.imp_rounds;
begin
  select * into rd from public.imp_rounds where room_id = p_room and phase <> 'result' order by number desc limit 1;
  if rd.id is null or rd.phase <> 'voting' then raise exception 'not_voting'; end if;
  if p_target = v_uid then raise exception 'self_vote'; end if;
  if not exists (select 1 from public.imp_players where room_id = p_room and user_id = p_target and is_active) then
    raise exception 'bad_target';
  end if;
  insert into public.imp_votes(round_id, voter_id, target_id) values (rd.id, v_uid, p_target)
  on conflict (round_id, voter_id) do nothing;
  return jsonb_build_object('ok', true);
end $$;

create or replace function public.imp_submit_guess(p_room uuid, p_text text) returns jsonb
language plpgsql security definer set search_path=public as $$
declare v_uid uuid := auth.uid(); rd public.imp_rounds; sec public.imp_round_secrets; v_ok boolean;
begin
  select * into rd from public.imp_rounds where room_id = p_room and phase <> 'result' order by number desc limit 1;
  if rd.id is null or rd.phase <> 'guess' then raise exception 'not_guess_phase'; end if;
  if rd.imposter_id <> v_uid then raise exception 'not_imposter'; end if;
  select * into sec from public.imp_round_secrets where round_id = rd.id;
  v_ok := public.imp_norm(p_text) = public.imp_norm(sec.word);
  update public.imp_rounds set guess = trim(coalesce(p_text,'')), guess_correct = v_ok where id = rd.id;
  perform public.imp_resolve(rd.id, 'guess');
  return jsonb_build_object('correct', v_ok);
end $$;

create or replace function public.imp_send_phrase(p_room uuid, p_phrase_id bigint) returns jsonb
language plpgsql security definer set search_path=public as $$
declare v_uid uuid := auth.uid(); v_text text; v_moment text; v_phase text;
begin
  if not exists (select 1 from public.imp_players where room_id = p_room and user_id = v_uid) then
    raise exception 'not_in_room';
  end if;
  select p.text, p.moment into v_text, v_moment from public.imp_phrases p where p.id = p_phrase_id;
  if v_text is null then raise exception 'bad_phrase'; end if;
  select coalesce(r.phase, '') into v_phase from public.imp_rounds r
   where r.room_id = p_room and r.phase <> 'result' order by r.number desc limit 1;
  -- the client can only send a line that belongs to the moment the room is actually in
  if v_moment <> public.imp_moment_of(coalesce(v_phase, '')) then raise exception 'bad_phrase'; end if;
  insert into public.imp_messages(room_id, user_id, text) values (p_room, v_uid, v_text);
  return jsonb_build_object('ok', true);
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
      'current_turn_user_id', case when rd.phase = 'turns' then rd.turn_order[rd.turn_index + 1] else null end,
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

grant execute on function
  public.imp_profile_upsert(text,text,text), public.imp_profile(), public.imp_create_room(text,text,int,text,boolean),
  public.imp_join_room(text,text), public.imp_public_rooms(), public.imp_leave_room(uuid), public.imp_start_round(uuid),
  public.imp_submit_answer(uuid,text), public.imp_request_early(uuid), public.imp_cast_vote(uuid,uuid),
  public.imp_submit_guess(uuid,text), public.imp_send_phrase(uuid,bigint), public.imp_sync(uuid)
to authenticated;
