-- The cron job handles the seven day purge on its own, but a project with cron paused must not let
-- a snapshot live forever. imp_daily_claim runs on every app open, so the purge rides along with it.

create or replace function public.imp_daily_claim()
returns integer
language plpgsql security definer set search_path to 'public'
as $function$
declare
  v_uid   uuid := auth.uid();
  v_today date := (now() at time zone 'Africa/Cairo')::date;
  v_bal   int;
begin
  if v_uid is null then return null; end if;
  perform public.imp_purge_deleted_accounts();
  insert into public.imp_profiles(id, display_name) values (v_uid, '') on conflict (id) do nothing;
  update public.imp_profiles
     set balance = balance + 100, daily_claimed_on = v_today
   where id = v_uid and (daily_claimed_on is null or daily_claimed_on < v_today);
  select balance into v_bal from public.imp_profiles where id = v_uid;
  return coalesce(v_bal, 100);
end $function$;
