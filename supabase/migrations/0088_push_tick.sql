-- The sender runs as an Edge Function (supabase/functions/imp_push): Postgres cannot sign a Google
-- token, the function can. This drops the attempt that could not work and leaves one small nudge
-- that runs every minute. The shared secret it sends lives in the vault, never in this file.
drop function if exists public.imp_push_drain();
drop function if exists public.imp_push_check();
drop function if exists public.imp_push_access_token();
drop function if exists public.imp_push_jwt();
drop table if exists public.imp_push_oauth;
drop table if exists public.imp_push_log;

-- the two jobs 0087 scheduled can never succeed; take them out wherever they are still running
do $d$ begin perform cron.unschedule('imp_push_drain'); exception when others then null; end $d$;
do $d$ begin perform cron.unschedule('imp_push_check'); exception when others then null; end $d$;

create or replace function public.imp_push_tick() returns bigint
language plpgsql security definer set search_path to 'public' as $f$
declare v_secret text;
begin
  select decrypted_secret into v_secret from vault.decrypted_secrets where name = 'push_secret';
  if v_secret is null then return null; end if;
  return net.http_post(
    url := 'https://zqixfmdohlllpxvxknjm.supabase.co/functions/v1/imp_push',
    body := '{}'::jsonb,
    headers := jsonb_build_object('Content-Type', 'application/json', 'x-push-secret', v_secret),
    timeout_milliseconds := 10000);
end $f$;

revoke all on function public.imp_push_tick() from public, anon, authenticated;

select cron.schedule('imp_push_tick', '* * * * *', $c$select public.imp_push_tick()$c$);
