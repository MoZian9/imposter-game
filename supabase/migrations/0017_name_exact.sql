-- 0017_name_exact.sql
-- The owner's rule, in his words: a name that only looks similar is accepted; only the same
-- characters are refused. A name must contain letters; digits only count alongside letters.

drop index if exists public.imp_profiles_namekey_uniq;
drop function if exists public.imp_name_key(text);

CREATE OR REPLACE FUNCTION public.imp_profile_upsert(p_name text, p_gender text DEFAULT NULL::text, p_avatar text DEFAULT NULL::text)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
declare v_uid uuid := auth.uid(); v_name text := trim(coalesce(p_name,''));
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  if char_length(v_name) < 2 or char_length(v_name) > 24 then raise exception 'bad_name'; end if;
  -- A name has to contain letters. Digits are fine next to letters (Zian29), but a name made
  -- of digits only, or of punctuation only, is refused.
  if v_name !~ '[A-Za-z]' and v_name !~ '[\u0600-\u06FF]' then raise exception 'bad_name'; end if;
  if exists (select 1 from public.imp_profiles where lower(display_name) = lower(v_name) and id <> v_uid) then
    raise exception 'name_taken';
  end if;
  insert into public.imp_profiles(id, display_name, gender, avatar)
  values (v_uid, v_name, p_gender, p_avatar)
  on conflict (id) do update set display_name = excluded.display_name,
     gender = coalesce(excluded.gender, public.imp_profiles.gender),
     avatar = coalesce(excluded.avatar, public.imp_profiles.avatar);
  return jsonb_build_object('id', v_uid, 'display_name', v_name);
end $function$;
