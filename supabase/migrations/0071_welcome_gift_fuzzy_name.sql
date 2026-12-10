-- The welcome gift now matches a name that is roughly Bimbo: exact, contained as a token with
-- letters or digits around it, or within two character edits of one of the accepted spellings.
create extension if not exists fuzzystrmatch;

create or replace function public.imp_name_match(p_name text)
returns text
language plpgsql
stable
as $fn$
declare n text; k text; d int;
begin
  n := public.imp_name_key(p_name);
  if n is null or n = '' then return null; end if;
  if exists (select 1 from public.imp_welcome_names w where w.name_key = n) then
    return 'exact';
  end if;
  if position('بيمبو' in n) > 0 or position('bimbo' in n) > 0 or position('bim80' in n) > 0 then
    return 'contains';
  end if;
  for k in select w.name_key from public.imp_welcome_names w loop
    d := levenshtein(n, k);
    if d <= 2 then return 'edits:' || k || ':' || d; end if;
  end loop;
  return null;
end $fn$;

create or replace function public.imp_welcome_claim()
returns jsonb
language plpgsql
security definer
set search_path to 'public'
as $function$
declare
  v_uid  uuid := auth.uid();
  v_name text;
  g      public.imp_welcome_names;
  v_bal  int;
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  if exists (select 1 from public.imp_welcome where user_id = v_uid) then
    return jsonb_build_object('show', false);
  end if;
  select display_name into v_name from public.imp_profiles where id = v_uid;
  if public.imp_name_match(v_name) is null then
    return jsonb_build_object('show', false);
  end if;
  -- every accepted spelling carries the same terms
  select * into g from public.imp_welcome_names order by name_key limit 1;
  if g.name_key is null then return jsonb_build_object('show', false); end if;
  insert into public.imp_welcome (user_id, coins) values (v_uid, g.coins) on conflict (user_id) do nothing;
  if not found then return jsonb_build_object('show', false); end if;
  update public.imp_profiles set balance = coalesce(balance, 0) + g.coins where id = v_uid
    returning balance into v_bal;
  return jsonb_build_object('show', true, 'coins', g.coins, 'balance', v_bal, 'text', g.message);
end $function$;
