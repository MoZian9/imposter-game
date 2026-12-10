-- The welcome gift now answers to an email address as well as a name: an address that was promised
-- the gift gets it whatever name the account ends up with. Same terms, same message, still once per
-- account (imp_welcome has one row per user_id), and a name match and an email match can never both
-- pay, because the grant row is written once and the second call sees it and stops.

create unique index if not exists imp_welcome_grants_email_key
  on public.imp_welcome_grants (email_key);

insert into public.imp_welcome_grants (email, coins, message, email_key)
values (
  'xxxahmed9talalxxx@gmail.com',
  1000,
  'أحلى 1000 كوين هدية من أخوك إللي بيحبك يا بيمبو ❤',
  lower(trim('xxxahmed9talalxxx@gmail.com'))
)
on conflict (email_key) do update
  set coins = excluded.coins,
      message = excluded.message,
      email = excluded.email;

create or replace function public.imp_welcome_claim()
returns jsonb
language plpgsql
security definer
set search_path to 'public'
as $function$
declare
  v_uid     uuid := auth.uid();
  v_name    text;
  v_mail    text;
  g         public.imp_welcome_names;
  e         public.imp_welcome_grants;
  v_coins   int;
  v_message text;
  v_bal     int;
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  if exists (select 1 from public.imp_welcome where user_id = v_uid) then
    return jsonb_build_object('show', false);
  end if;

  select display_name into v_name from public.imp_profiles where id = v_uid;
  select lower(trim(email)) into v_mail from auth.users where id = v_uid;

  -- the email binding wins when the address was promised the gift, whatever the name is
  if v_mail is not null and v_mail <> '' then
    select * into e from public.imp_welcome_grants where email_key = v_mail limit 1;
  end if;

  if e.email_key is not null then
    v_coins := e.coins;
    v_message := e.message;
  elsif public.imp_name_match(v_name) is not null then
    -- every accepted spelling carries the same terms
    select * into g from public.imp_welcome_names order by name_key limit 1;
    if g.name_key is null then return jsonb_build_object('show', false); end if;
    v_coins := g.coins;
    v_message := g.message;
  else
    return jsonb_build_object('show', false);
  end if;

  insert into public.imp_welcome (user_id, coins) values (v_uid, v_coins) on conflict (user_id) do nothing;
  if not found then return jsonb_build_object('show', false); end if;
  update public.imp_profiles set balance = coalesce(balance, 0) + v_coins where id = v_uid
    returning balance into v_bal;
  return jsonb_build_object('show', true, 'coins', v_coins, 'balance', v_bal, 'text', v_message);
end $function$;
