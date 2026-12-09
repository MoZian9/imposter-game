-- The same Gmail box can be typed many ways. One key per mailbox, so the binding holds however it
-- is written: dots and a +suffix in a Gmail address are the same account.
create or replace function public.imp_email_key(p_email text)
returns text
language sql immutable
as $$
  with x as (select lower(trim(coalesce(p_email, ''))) as e),
       p as (select split_part(e, '@', 1) as local, split_part(e, '@', 2) as dom from x)
  select case
           when p.dom in ('gmail.com', 'googlemail.com')
             then replace(split_part(p.local, '+', 1), '.', '') || '@gmail.com'
           else p.local || '@' || p.dom
         end
  from p
$$;

alter table public.imp_welcome_grants add column if not exists email_key text;
update public.imp_welcome_grants set email_key = public.imp_email_key(email) where email_key is null;
alter table public.imp_welcome_grants alter column email_key set not null;
create unique index if not exists imp_welcome_grants_key_idx on public.imp_welcome_grants(email_key);

create or replace function public.imp_welcome_claim()
returns jsonb
language plpgsql
security definer
set search_path to 'public'
as $$
declare
  v_uid uuid := auth.uid();
  v_email text;
  v_key text;
  g public.imp_welcome_grants;
  v_bal int;
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  if exists (select 1 from public.imp_welcome where user_id = v_uid) then
    return jsonb_build_object('show', false);
  end if;
  v_email := coalesce(auth.jwt() ->> 'email', '');
  if v_email = '' then
    select email into v_email from auth.users where id = v_uid;
  end if;
  v_key := public.imp_email_key(v_email);
  if v_key = '' or v_key is null then return jsonb_build_object('show', false); end if;
  select * into g from public.imp_welcome_grants where email_key = v_key;
  if g.email_key is null then return jsonb_build_object('show', false); end if;
  insert into public.imp_welcome(user_id, coins) values (v_uid, g.coins) on conflict (user_id) do nothing;
  if not found then return jsonb_build_object('show', false); end if;
  update public.imp_profiles set balance = coalesce(balance, 0) + g.coins where id = v_uid
    returning balance into v_bal;
  return jsonb_build_object('show', true, 'coins', g.coins, 'balance', v_bal, 'text', g.message);
end $$;

revoke all on function public.imp_welcome_claim() from public;
grant execute on function public.imp_welcome_claim() to authenticated;
