-- The update check has to answer a client that is not signed in. A player stuck on
-- the sign-in screen still needs to know a new build exists, so this stops asking
-- who is calling. Nothing private is in here: version, link, digest.
create or replace function public.imp_latest_release() returns jsonb
language plpgsql security definer set search_path=public as $$
declare v jsonb;
begin
  select jsonb_build_object('version_code', version_code, 'version_name', version_name,
                            'apk_url', apk_url, 'sha256', sha256, 'notes', notes, 'created_at', created_at)
    into v from public.imp_releases order by version_code desc limit 1;
  return coalesce(v, '{}'::jsonb);
end $$;

grant execute on function public.imp_latest_release() to anon, authenticated;
