-- The player who never votes loses the round price, exactly like a wrong vote, and his missing
-- vote is counted as a wrong vote in the imposter's favour. The 30 second window stays.
update public.imp_rules set v = -20 where k = 'no_vote_penalty';
update public.imp_rules set v = 30 where k = 'vote_grace_seconds';

CREATE OR REPLACE FUNCTION public.imp_resolve(p_round uuid, p_reason text)
 RETURNS void
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
declare
  rd public.imp_rounds; r public.imp_rooms; sec public.imp_round_secrets;
  p record; d int; v_delta jsonb := '[]'::jsonb; v_votes jsonb; v_wrong int; v_novotes int; v_voting boolean;
begin
  select * into rd from public.imp_rounds where id = p_round for update;
  if rd.id is null or rd.phase = 'result' then return; end if;
  select * into r from public.imp_rooms where id = rd.room_id;
  select * into sec from public.imp_round_secrets where round_id = rd.id;
  -- a round that reached the vote is settled by votes; anything else is not
  v_voting := (rd.phase = 'voting');
  select count(*) into v_novotes from public.imp_players pl
    where pl.room_id = rd.room_id and pl.is_active and not (pl.user_id = any(rd.imposter_ids))
      and not exists (select 1 from public.imp_votes v where v.round_id = rd.id and v.voter_id = pl.user_id);

  select count(*) into v_wrong from public.imp_votes v
    join public.imp_players pl on pl.room_id = rd.room_id and pl.user_id = v.voter_id and pl.is_active
    where v.round_id = rd.id and not (v.voter_id = any(rd.imposter_ids)) and not (v.target_id = any(rd.imposter_ids));
  -- a player who never voted is counted as a wrong vote, in the imposter's favour
  if v_voting then v_wrong := v_wrong + v_novotes; end if;
  for p in select user_id from public.imp_players where room_id = rd.room_id and is_active loop
    if p.user_id = any(rd.imposter_ids) then
      if coalesce(rd.caught, false) then
        d := case when coalesce(rd.guess_correct, false)
                  then public.imp_rule('imposter_correct_guess_points') else -public.imp_rule('round_loss_points') end;
      else
        d := 20 * v_wrong;
      end if;
    else
      if exists (select 1 from public.imp_votes where round_id = rd.id and voter_id = p.user_id) then
        d := case when (select target_id from public.imp_votes where round_id = rd.id and voter_id = p.user_id) = any(rd.imposter_ids)
                  then 20 else -public.imp_rule('round_loss_points') end;
      else
        -- silence is a wrong vote: he pays for the round, and the imposter is credited for it
        d := case when v_voting then -public.imp_rule('round_loss_points') else 0 end;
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
end $function$
;

CREATE OR REPLACE FUNCTION public.imp_tick(p_room uuid)
 RETURNS void
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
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
        update public.imp_players set is_active = false, score = score - public.imp_rule('round_loss_points') where room_id = p_room and user_id = v_out;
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
      -- the settlement charges the player who never voted; charging him here too would be twice
      perform public.imp_finish_voting(rd.id);
    end if;
    return;
  end if;
  if rd.phase = 'guess' and now() >= rd.phase_ends_at then
    perform public.imp_resolve(rd.id, 'guess_timeout');
    return;
  end if;
end $function$
;
