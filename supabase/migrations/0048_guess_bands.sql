-- One more notch tighter: two letters of slack only for words of nine letters or more.
create or replace function public.imp_guess_match(p_guess text, p_word text)
returns boolean language plpgsql immutable as $function$
declare
  a text := public.imp_guess_norm(p_guess); b text := public.imp_guess_norm(p_word);
  L int; allowed int; dist int;
begin
  if a = '' or b = '' then return false; end if;
  if a = b then return true; end if;
  L := greatest(length(a), length(b));
  allowed := case when L <= 3 then 0 when L <= 8 then 1 else 2 end;
  if abs(length(a) - length(b)) > allowed then return false; end if;
  dist := public.imp_lev(a, b);
  return dist <= allowed and dist <= ceil(L / 4.0);
end $function$;
