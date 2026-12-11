-- Which ways into this account actually work. The app used to guess from the identities list, and
-- a Google account that later had a password set has a password but no "email" identity, so the
-- screen said "no password" about an account that had one. The truth lives here: a password is a
-- password when auth.users holds one, and Google is linked when its identity exists.
create or replace function public.imp_signin_methods() returns jsonb
language plpgsql security definer set search_path to 'public' as $f$
declare v_uid uuid := auth.uid(); v_pw boolean; v_google boolean;
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  select coalesce(u.encrypted_password, '') <> '' into v_pw from auth.users u where u.id = v_uid;
  select exists (select 1 from auth.identities i where i.user_id = v_uid and i.provider = 'google')
    into v_google;
  return jsonb_build_object('password', coalesce(v_pw, false), 'google', coalesce(v_google, false));
end $f$;

revoke all on function public.imp_signin_methods() from public, anon;
grant execute on function public.imp_signin_methods() to authenticated;
