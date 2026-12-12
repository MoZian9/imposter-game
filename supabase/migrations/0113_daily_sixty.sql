-- The daily gift is 60 coins, not 100 (owner, 12 December): the recurring game reward is 60, the
-- update reward stays 40, and a friend's gift stays 20. The timing is untouched: once per 24 hours.
-- Prepared only - not applied yet.

CREATE OR REPLACE FUNCTION public.imp_daily_claim()
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
declare
  v_uid   uuid := auth.uid();
  v_today date := (now() at time zone 'Africa/Cairo')::date;
  v_coins int := 60;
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
end $function$

grant execute on function public.imp_daily_claim() to authenticated;
