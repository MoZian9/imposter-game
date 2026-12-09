-- A guess that is the word with a spelling mistake is still a correct guess.
-- Normalise hard, then allow a small edit distance that scales with length:
-- 3 letters or fewer must match exactly, 4 to 6 tolerate one letter, 7 and up tolerate two.
create or replace function public.imp_guess_norm(p text)
returns text language sql immutable as $function$
  select regexp_replace(
           regexp_replace(
             translate(lower(coalesce(p,'')), 'أإآاةىئؤًٌٍَُِّْـء', 'ااااهييوي'),
             '(.)\1+', '\1', 'g'),
           '\s+', '', 'g');
$function$;

create or replace function public.imp_lev(a text, b text)
returns int language plpgsql immutable as $function$
declare
  s text := coalesce(a,''); t text := coalesce(b,'');
  n int := length(s); m int := length(t);
  prev int[]; cur int[]; i int; j int; cost int; tmp int[];
begin
  if n = 0 then return m; end if;
  if m = 0 then return n; end if;
  prev := array(select generate_series(0, m));
  for i in 1..n loop
    cur := array[ i ] || array(select 0 from generate_series(1, m));
    for j in 1..m loop
      cost := case when substr(s, i, 1) = substr(t, j, 1) then 0 else 1 end;
      cur[j+1] := least(cur[j] + 1, prev[j+1] + 1, prev[j] + cost);
    end loop;
    prev := cur;
  end loop;
  return prev[m+1];
end $function$;

create or replace function public.imp_guess_match(p_guess text, p_word text)
returns boolean language plpgsql immutable as $function$
declare
  a text := public.imp_guess_norm(p_guess); b text := public.imp_guess_norm(p_word);
  L int; allowed int;
begin
  if a = '' or b = '' then return false; end if;
  if a = b then return true; end if;
  L := greatest(length(a), length(b));
  allowed := case when L <= 3 then 0 when L <= 6 then 1 else 2 end;
  return public.imp_lev(a, b) <= allowed;
end $function$;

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
  v_ok := public.imp_guess_match(p_text, sec.word);
  insert into public.imp_guesses(round_id, user_id, text, correct)
  values (rd.id, v_uid, trim(coalesce(p_text, '')), v_ok)
  on conflict (round_id, user_id) do update
    set text = excluded.text, correct = excluded.correct, created_at = now();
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
