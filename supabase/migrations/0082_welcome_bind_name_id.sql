-- The welcome gift answers to three exact bindings: the email address, the player id, and the display
-- name. One row per binding, all of them carrying the same 1000 coins and the same sentence, and the
-- claim row in imp_welcome is still one per user_id, so an account that matches more than one binding
-- is paid once and only once.
--
-- imp_welcome_grants could not take the extra keys (email is its primary key), so the bindings live
-- here instead. Its single email row was moved into this table.

create table if not exists public.imp_welcome_binds (
  id bigint generated always as identity primary key,
  kind text not null check (kind in ('email', 'name', 'player_id')),
  key text not null,
  coins integer not null default 1000,
  message text not null,
  created_at timestamptz not null default now()
);

create unique index if not exists imp_welcome_binds_kind_key
  on public.imp_welcome_binds (kind, key);

alter table public.imp_welcome_binds enable row level security;
-- no policies: the claim function below is the only reader, and nothing in the app writes rules

insert into public.imp_welcome_binds (kind, key, coins, message)
select 'email', lower(trim('xxxahmed9talalxxx@gmail.com')), 1000,
       'أحلى 1000 كوين هدية من أخوك إللي بيحبك يا بيمبو ❤'
where not exists (select 1 from public.imp_welcome_binds
                   where kind = 'email' and key = lower(trim('xxxahmed9talalxxx@gmail.com')));

insert into public.imp_welcome_binds (kind, key, coins, message)
select 'name', public.imp_name_key('8imbo'), 1000,
       'أحلى 1000 كوين هدية من أخوك إللي بيحبك يا بيمبو ❤'
where not exists (select 1 from public.imp_welcome_binds
                   where kind = 'name' and key = public.imp_name_key('8imbo'));

insert into public.imp_welcome_binds (kind, key, coins, message)
select 'player_id', upper(trim('Z298676')), 1000,
       'أحلى 1000 كوين هدية من أخوك إللي بيحبك يا بيمبو ❤'
where not exists (select 1 from public.imp_welcome_binds
                   where kind = 'player_id' and key = upper(trim('Z298676')));

create or replace function public.imp_welcome_claim()
returns jsonb
language plpgsql
security definer
set search_path to 'public'
as $function$
declare
  v_uid     uuid := auth.uid();
  v_name    text;
  v_pid     text;
  v_mail    text;
  v_nkey    text;
  b         public.imp_welcome_binds;
  g         public.imp_welcome_names;
  v_coins   int;
  v_message text;
  v_bal     int;
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  if exists (select 1 from public.imp_welcome where user_id = v_uid) then
    return jsonb_build_object('show', false);
  end if;

  select display_name, player_id into v_name, v_pid from public.imp_profiles where id = v_uid;
  select lower(trim(email)) into v_mail from auth.users where id = v_uid;
  v_nkey := public.imp_name_key(v_name);

  -- an exact binding wins over the name rules, whatever the name has been changed to
  select * into b from public.imp_welcome_binds r
   where (r.kind = 'email' and r.key = coalesce(v_mail, ''))
      or (r.kind = 'player_id' and r.key = upper(coalesce(v_pid, '')))
      or (r.kind = 'name' and r.key = coalesce(v_nkey, ''))
   order by case
              when r.kind = 'email' and r.key = coalesce(v_mail, '') then 1
              when r.kind = 'player_id' and r.key = upper(coalesce(v_pid, '')) then 2
              else 3
            end
   limit 1;

  if b.id is not null then
    v_coins := b.coins;
    v_message := b.message;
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

-- the email row that used to live in imp_welcome_grants now lives above, so there is one rule table
delete from public.imp_welcome_grants where email_key = lower(trim('xxxahmed9talalxxx@gmail.com'));
