-- The guess phase belongs to every imposter, not only the first one, and it opens after every vote.
-- A correct guess pays 20; a wrong guess pays nothing (it used to cost him 20).
create table if not exists public.imp_guesses (
  round_id uuid not null references public.imp_rounds(id) on delete cascade,
  user_id uuid not null,
  text text not null,
  correct boolean not null default false,
  created_at timestamptz not null default now(),
  primary key (round_id, user_id)
);
alter table public.imp_guesses enable row level security;

CREATE OR REPLACE FUNCTION public.imp_submit_guess(p_room uuid, p_text text)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
declare
  v_uid uuid := auth.uid(); rd public.imp_rounds; sec public.imp_round_secrets;
  v_ok boolean; v_need int; v_have int;
begin
  select * into rd from public.imp_rounds where room_id = p_room and phase <> 'result' order by number desc limit 1;
  if rd.id is null or rd.phase <> 'guess' then raise exception 'not_guess_phase'; end if;
  if not (v_uid = any(rd.imposter_ids)) then raise exception 'not_imposter'; end if;
  select * into sec from public.imp_round_secrets where round_id = rd.id;
  v_ok := public.imp_norm(p_text) = public.imp_norm(sec.word);
  insert into public.imp_guesses(round_id, user_id, text, correct)
  values (rd.id, v_uid, trim(coalesce(p_text, '')), v_ok)
  on conflict (round_id, user_id) do update
    set text = excluded.text, correct = excluded.correct, created_at = now();
  -- the old single-guess columns stay for the first imposter, so older screens keep working
  if v_uid = rd.imposter_id then
    update public.imp_rounds set guess = trim(coalesce(p_text, '')), guess_correct = v_ok where id = rd.id;
  end if;
  select count(distinct user_id) into v_have from public.imp_guesses where round_id = rd.id;
  v_need := coalesce(array_length(rd.imposter_ids, 1), 1);
  if v_have >= v_need then
    perform public.imp_resolve(rd.id, 'guess');
  end if;
  return jsonb_build_object('correct', v_ok);
end $function$;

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
  else
    select target_id into v_top from public.imp_votes where round_id = rd.id and not (voter_id = any(rd.imposter_ids))
      group by target_id having count(*) = v_topn limit 1;
    select count(*) into v_ties from (
      select target_id from public.imp_votes where round_id = rd.id and not (voter_id = any(rd.imposter_ids))
      group by target_id having count(*) = v_topn) y;
    update public.imp_rounds set caught = (v_top = any(rd.imposter_ids) and v_ties = 1),
      caught_id = case when (v_top = any(rd.imposter_ids) and v_ties = 1) then v_top else null end where id = rd.id;
  end if;
  -- the guess phase is for the imposters, whether or not they were caught
  if coalesce(array_length(rd.imposter_ids, 1), 0) > 0 then
    update public.imp_rounds set phase = 'guess', phase_ends_at = now() + interval '20 seconds' where id = rd.id;
  else
    perform public.imp_resolve(rd.id, 'votes');
  end if;
end $function$;

CREATE OR REPLACE FUNCTION public.imp_resolve(p_round uuid, p_reason text)
 RETURNS void
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
declare
  rd public.imp_rounds; r public.imp_rooms; sec public.imp_round_secrets;
  p record; d int; v_delta jsonb := '[]'::jsonb; v_votes jsonb; v_wrong int; v_novotes int; v_voting boolean;
  v_guesses jsonb;
begin
  select * into rd from public.imp_rounds where id = p_round for update;
  if rd.id is null or rd.phase = 'result' then return; end if;
  select * into r from public.imp_rooms where id = rd.room_id;
  select * into sec from public.imp_round_secrets where round_id = rd.id;
  -- a round that reached the vote is settled by votes; anything else is not
  v_voting := (rd.phase in ('voting', 'guess'));
  select count(*) into v_novotes from public.imp_players pl
    where pl.room_id = rd.room_id and pl.is_active and not (pl.user_id = any(rd.imposter_ids))
      and not exists (select 1 from public.imp_votes v where v.round_id = rd.id and v.voter_id = pl.user_id);

  select count(*) into v_wrong from public.imp_votes v
    join public.imp_players pl on pl.room_id = rd.room_id and pl.user_id = v.voter_id and pl.is_active
    where v.round_id = rd.id and not (v.voter_id = any(rd.imposter_ids)) and not (v.target_id = any(rd.imposter_ids));
  -- a player who never voted is counted as a wrong vote, in the imposter's favour
  if v_voting then v_wrong := v_wrong + v_novotes; end if;

  select coalesce(jsonb_agg(jsonb_build_object('user_id', g.user_id, 'text', g.text, 'correct', g.correct)), '[]'::jsonb)
    into v_guesses from public.imp_guesses g where g.round_id = rd.id;

  for p in select user_id from public.imp_players where room_id = rd.room_id and is_active loop
    if p.user_id = any(rd.imposter_ids) then
      d := 0;
      -- a wrong guess costs nothing; only a correct one pays
      if exists (select 1 from public.imp_guesses g where g.round_id = rd.id and g.user_id = p.user_id and g.correct)
         or (p.user_id = rd.imposter_id and coalesce(rd.guess_correct, false)) then
        d := d + public.imp_rule('imposter_correct_guess_points');
      end if;
      -- an imposter nobody caught is paid for every wrong vote against the others
      if not coalesce(rd.caught, false) then d := d + 20 * v_wrong; end if;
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
      'guesses', v_guesses,
      'votes', v_votes, 'deltas', v_delta)
    where id = rd.id;

  -- a vote is the end of the room, so the room closes on its standings
  if p_reason in ('votes', 'guess_timeout', 'guess') then
    update public.imp_rooms set status = 'ended', paused_at = null, paused_by = null where id = rd.room_id;
  end if;
end $function$;
