-- One account gets a welcome: the name test is the whole gate, so it is written down and testable.
create table if not exists public.imp_welcome (
  user_id uuid primary key,
  coins integer not null default 0,
  created_at timestamptz not null default now()
);
alter table public.imp_welcome enable row level security;

/**
 * Is this display name the nickname we are looking for?
 * The whole name has to be the nickname after normalisation, never a piece of a longer word, so a
 * real name that happens to contain those letters (Abimbola, for one) never matches.
 */
create or replace function public.imp_welcome_match(p_name text)
returns boolean
language plpgsql immutable
as $$
declare
  base text;
  cands text[] := '{}';
  c text;
  p text;
  i int;
begin
  if p_name is null or trim(p_name) = '' then return false; end if;
  -- 1. lower case, Arabic-Indic digits to Latin ones, Arabic letter shapes unified
  base := translate(lower(trim(p_name)), '٠١٢٣٤٥٦٧٨٩۰۱۲۳۴۵۶۷۸۹', '01234567890123456789');
  base := translate(base, 'أإآٱىة', 'اااايه');
  -- 2. spaces, dots, dashes, apostrophes and anything else that is not a letter or digit go
  base := regexp_replace(base, '[^a-z0-9\u0600-\u06FF]', '', 'g');
  -- 3. the Arabic spelling of the same nickname
  if base = 'بيمبو' then return true; end if;
  -- 4. two readings of the digits, because either can be the right one:
  --    digits read as letters (8=b, 1=i, 0=o, 3=e, 4=a, 5=s, 7=t), and digits dropped from the end
  cands := array[
    regexp_replace(translate(base, '0134578', 'oieastb'), '[0-9]', '', 'g'),
    translate(regexp_replace(base, '[0-9]+$', ''), '0134578', 'oieastb')
  ];
  foreach c in array cands loop
    c := regexp_replace(c, '[0-9]', '', 'g');
    -- 5. a doubled letter is the same letter
    c := regexp_replace(c, '(.)\1+', '\1', 'g');
    -- 6. a short word people put in front of a nickname
    foreach p in array array['da', 'el', 'al', 'the', 'abo', 'abou', 'bin'] loop
      if c = p || 'bimbo' then return true; end if;
    end loop;
    if c = 'bimbo' then return true; end if;
  end loop;
  -- 7. the nickname as one whole word inside a longer name, never as a piece of a word:
  --    "Mohamed Bimbo" matches, "Abimbola" and "Bimboland" do not
  if position(' ' in trim(p_name)) > 0 then
    foreach p in array regexp_split_to_array(trim(p_name), '\s+') loop
      if p <> trim(p_name) and public.imp_welcome_match(p) then return true; end if;
    end loop;
  end if;
  return false;
end $$;

/** The one-time welcome. Records the account before crediting, so it can never fire twice. */
create or replace function public.imp_welcome_claim()
returns jsonb
language plpgsql
security definer
set search_path to 'public'
as $$
declare
  v_uid uuid := auth.uid();
  v_name text;
  v_bal int;
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  if exists (select 1 from public.imp_welcome where user_id = v_uid) then
    return jsonb_build_object('show', false);
  end if;
  select display_name into v_name from public.imp_profiles where id = v_uid;
  if not public.imp_welcome_match(v_name) then
    return jsonb_build_object('show', false);
  end if;
  insert into public.imp_welcome(user_id, coins) values (v_uid, 1000) on conflict (user_id) do nothing;
  if not found then return jsonb_build_object('show', false); end if;
  update public.imp_profiles set balance = coalesce(balance, 0) + 1000 where id = v_uid
    returning balance into v_bal;
  return jsonb_build_object('show', true, 'coins', 1000, 'balance', v_bal,
    'text', 'نزلك 1000 كوين هدية يا بيمبو من أخوك زيان ❤');
end $$;

revoke all on function public.imp_welcome_claim() from public;
grant execute on function public.imp_welcome_claim() to authenticated;
