-- 0016_name_key.sql
-- Two players cannot have names that only look different.

create or replace function public.imp_name_key(p text) returns text
language plpgsql immutable as $fn$
declare s text;
begin
  s := lower(coalesce(p, ''));
  -- Arabic digits to ASCII, so ٥ and 5 are the same digit
  s := translate(s, '٠١٢٣٤٥٦٧٨٩', '0123456789');
  -- letter shapes that Arabic readers treat as the same letter
  s := translate(s, 'أإآٱ', 'اااا');
  s := translate(s, 'ة', 'ه');
  s := translate(s, 'ىئ', 'يي');
  s := translate(s, 'ؤ', 'و');
  -- diacritics and the tatweel carry no identity
  s := translate(s, 'ـًٌٍَُِّْ', '');
  -- the characters people swap in to fake a different name
  s := translate(s, '0134567892@$!|l', 'oieasstbgzasiil');
  s := regexp_replace(s, '[^a-z0-9ء-ي]', '', 'g');
  -- a run of the same letter is the same letter
  s := regexp_replace(s, '(.)\1+', '\1', 'g');
  return s;
end $fn$;

create unique index if not exists imp_profiles_namekey_uniq
  on public.imp_profiles (public.imp_name_key(display_name))
  where coalesce(display_name, '') <> '';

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
  if exists (select 1 from public.imp_profiles where lower(display_name) = lower(v_name) and id <> v_uid) then
    raise exception 'name_taken';
  end if;
  -- A name that only looks different is still the same name: Z1an, Zian, z_i_a_n and Ziaaan
  -- all reduce to the same skeleton, so none of them can sit next to another in the game.
  if exists (select 1 from public.imp_profiles
              where id <> v_uid and coalesce(display_name, '') <> ''
                and public.imp_name_key(display_name) = public.imp_name_key(v_name)) then
    raise exception 'name_similar';
  end if;
  insert into public.imp_profiles(id, display_name, gender, avatar)
  values (v_uid, v_name, p_gender, p_avatar)
  on conflict (id) do update set display_name = excluded.display_name,
     gender = coalesce(excluded.gender, public.imp_profiles.gender),
     avatar = coalesce(excluded.avatar, public.imp_profiles.avatar);
  return jsonb_build_object('id', v_uid, 'display_name', v_name);
end $function$;
