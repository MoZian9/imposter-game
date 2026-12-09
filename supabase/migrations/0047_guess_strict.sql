-- Tighten the fuzzy guess: strip a leading "ال" per word, and never accept when the two strings
-- differ by more than the length allows. "تليفون" must not pass for "تليفزيون".
create or replace function public.imp_guess_norm(p text)
returns text language sql immutable as $function$
  select regexp_replace(
           (select string_agg(regexp_replace(tok, '^ال', ''), '' order by ord)
              from unnest(string_to_array(
                     regexp_replace(
                       translate(lower(coalesce(p,'')), 'أإآاةىئؤًٌٍَُِّْـء', 'ااااهييوي'),
                       '\s+', ' ', 'g'), ' ')) with ordinality as u(tok, ord)
             where tok <> ''),
           '(.)\1+', '\1', 'g');
$function$;

create or replace function public.imp_guess_match(p_guess text, p_word text)
returns boolean language plpgsql immutable as $function$
declare
  a text := public.imp_guess_norm(p_guess); b text := public.imp_guess_norm(p_word);
  L int; allowed int; dist int;
begin
  if a = '' or b = '' then return false; end if;
  if a = b then return true; end if;
  L := greatest(length(a), length(b));
  allowed := case when L <= 3 then 0 when L <= 6 then 1 else 2 end;
  if abs(length(a) - length(b)) > allowed then return false; end if;
  dist := public.imp_lev(a, b);
  return dist <= allowed and dist <= ceil(L / 4.0);
end $function$;
