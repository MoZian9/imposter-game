-- The privacy policy promises that sent notifications are deleted after seven days. Until now
-- nothing ever removed them. This is the one place that does, on its own schedule.
create or replace function public.imp_purge_pushes() returns int
language plpgsql security definer set search_path to 'public' as $f$
declare v_n int;
begin
  delete from public.imp_push_outbox where created_at < now() - interval '7 days';
  get diagnostics v_n = row_count;
  return v_n;
end $f$;

revoke all on function public.imp_purge_pushes() from public, anon, authenticated;

do $do$ begin
  if not exists (select 1 from cron.job where jobname = 'imp_purge_pushes') then
    perform cron.schedule('imp_purge_pushes', '40 3 * * *', 'select public.imp_purge_pushes()');
  end if;
end $do$;
