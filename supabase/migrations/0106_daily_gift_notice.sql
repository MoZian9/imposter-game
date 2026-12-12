-- The daily 100 was credited silently. The app now says it out loud, so the claim has to answer
-- whether it actually granted today, and how much - not just the balance.
drop function if exists public.imp_daily_claim();
create function public.imp_daily_claim() returns jsonb
language plpgsql security definer set search_path to 'public' as $f$
declare
  v_uid   uuid := auth.uid();
  v_today date := (now() at time zone 'Africa/Cairo')::date;
  v_coins int := 100;
  v_bal   int;
  v_n     int := 0;
begin
  if v_uid is null then return jsonb_build_object('granted', false, 'coins', 0, 'balance', 0); end if;
  perform public.imp_purge_deleted_accounts();
  insert into public.imp_profiles(id, display_name) values (v_uid, '') on conflict (id) do nothing;
  update public.imp_profiles
     set balance = balance + v_coins, daily_claimed_on = v_today
   where id = v_uid and (daily_claimed_on is null or daily_claimed_on < v_today);
  get diagnostics v_n = row_count;
  select balance into v_bal from public.imp_profiles where id = v_uid;
  return jsonb_build_object('granted', v_n > 0, 'coins', case when v_n > 0 then v_coins else 0 end,
                            'balance', coalesce(v_bal, 0));
end $f$;

-- imp_balance keeps answering with the balance alone, and adds what the claim did, so whichever
-- screen asks first is the one that can show the gift.
create or replace function public.imp_balance() returns jsonb
language plpgsql security definer set search_path to 'public' as $f$
declare v_uid uuid := auth.uid(); v int; d jsonb;
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  d := public.imp_daily_claim();
  select balance into v from public.imp_profiles where id = v_uid;
  return jsonb_build_object('balance', coalesce(v, 100),
                            'daily_granted', coalesce((d->>'granted')::boolean, false),
                            'daily_coins', coalesce((d->>'coins')::int, 0));
end $f$;
