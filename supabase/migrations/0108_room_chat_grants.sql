-- Two things found from a live 403 and a live 400 in the same minute.
--
-- 1. The room chat, the invite and the friend-list-opened call were created without EXECUTE for
--    `authenticated`, so every one of them answered 403 and the app showed its generic "something
--    went wrong". They are client calls: they need the grant. The cron-only functions next to them
--    (purge, sweep, push tick, notify) stay closed on purpose.
grant execute on function public.imp_send_message(uuid, text) to authenticated;
grant execute on function public.imp_invite_send(uuid, uuid) to authenticated;
grant execute on function public.imp_friend_opened(uuid) to authenticated;

-- 2. The verification guard now refuses only the app's own role. The first version refused every
--    role but service_role, which also blocked the owner's own SQL session.
create or replace function public.imp_guard_verified()
returns trigger language plpgsql set search_path to 'public' as $f$
declare v_role text := current_setting('request.jwt.claim.role', true);
begin
  if new.is_verified is distinct from old.is_verified and coalesce(v_role, '') = 'authenticated' then
    raise exception 'not_allowed';
  end if;
  return new;
end $f$;
