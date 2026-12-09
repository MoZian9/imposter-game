-- The gift is bound to one account by email, not by name. The name check is gone from the gate.
create table if not exists public.imp_welcome_grants (
  email text primary key,
  coins integer not null default 1000,
  message text not null,
  created_at timestamptz not null default now()
);
alter table public.imp_welcome_grants enable row level security;

insert into public.imp_welcome_grants(email, coins, message)
values (lower('xxxahmed9talalxxx@gmail.com'), 1000, 'نزلك 1000 كوين هدية يا بيمبو من أخوك زيان ❤')
on conflict (email) do update set coins = excluded.coins, message = excluded.message;

create or replace function public.imp_welcome_claim()
returns jsonb
language plpgsql
security definer
set search_path to 'public'
as $$
declare
  v_uid uuid := auth.uid();
  v_email text;
  g public.imp_welcome_grants;
  v_bal int;
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  if exists (select 1 from public.imp_welcome where user_id = v_uid) then
    return jsonb_build_object('show', false);
  end if;
  v_email := lower(trim(coalesce(auth.jwt() ->> 'email', '')));
  if v_email = '' then
    select lower(trim(email)) into v_email from auth.users where id = v_uid;
  end if;
  if v_email = '' or v_email is null then return jsonb_build_object('show', false); end if;
  select * into g from public.imp_welcome_grants where email = v_email;
  if g.email is null then return jsonb_build_object('show', false); end if;
  insert into public.imp_welcome(user_id, coins) values (v_uid, g.coins) on conflict (user_id) do nothing;
  if not found then return jsonb_build_object('show', false); end if;
  update public.imp_profiles set balance = coalesce(balance, 0) + g.coins where id = v_uid
    returning balance into v_bal;
  return jsonb_build_object('show', true, 'coins', g.coins, 'balance', v_bal, 'text', g.message);
end $$;

revoke all on function public.imp_welcome_claim() from public;
grant execute on function public.imp_welcome_claim() to authenticated;

-- nothing calls the name test any more
drop function if exists public.imp_welcome_match(text);
