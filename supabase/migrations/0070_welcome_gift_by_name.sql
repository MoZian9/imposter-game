-- The welcome gift is tied to the player name now, not to an email address.
-- Name matching is generous on letter forms and spacing but exact on the name itself, so only
-- the names in this table can ever collect it.
create or replace function public.imp_name_key(p_name text)
returns text
language sql
immutable
as $fn$
  select regexp_replace(
           translate(
             lower(btrim(coalesce(p_name, ''))),
             'أإآٱىـًٌٍَُِّْٰ',
             'ااااي'
           ),
           '\s+', ' ', 'g')
$fn$;

create table if not exists public.imp_welcome_names (
  name_key   text primary key,
  coins      int  not null,
  message    text not null,
  created_at timestamptz not null default now()
);
alter table public.imp_welcome_names enable row level security;

insert into public.imp_welcome_names (name_key, coins, message)
values
  (public.imp_name_key('بيمبو'),   1000, 'أحلى 1000 كوين هدية من أخوك إللي بيحبك يا بيمبو ❤'),
  (public.imp_name_key('دا بيمبو'), 1000, 'أحلى 1000 كوين هدية من أخوك إللي بيحبك يا بيمبو ❤'),
  (public.imp_name_key('Bimbo'),    1000, 'أحلى 1000 كوين هدية من أخوك إللي بيحبك يا بيمبو ❤'),
  (public.imp_name_key('Da Bimbo'), 1000, 'أحلى 1000 كوين هدية من أخوك إللي بيحبك يا بيمبو ❤'),
  (public.imp_name_key('Bim80'),    1000, 'أحلى 1000 كوين هدية من أخوك إللي بيحبك يا بيمبو ❤')
on conflict (name_key) do update set coins = excluded.coins, message = excluded.message;

-- the email binding is gone: the grant no longer looks at an address at all
delete from public.imp_welcome_grants;

create or replace function public.imp_welcome_claim()
returns jsonb
language plpgsql
security definer
set search_path to 'public'
as $function$
declare
  v_uid  uuid := auth.uid();
  v_name text;
  v_key  text;
  g      public.imp_welcome_names;
  v_bal  int;
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  -- one per account, ever
  if exists (select 1 from public.imp_welcome where user_id = v_uid) then
    return jsonb_build_object('show', false);
  end if;
  select display_name into v_name from public.imp_profiles where id = v_uid;
  v_key := public.imp_name_key(v_name);
  if v_key = '' or v_key is null then return jsonb_build_object('show', false); end if;
  select * into g from public.imp_welcome_names where name_key = v_key;
  if g.name_key is null then return jsonb_build_object('show', false); end if;
  insert into public.imp_welcome (user_id, coins) values (v_uid, g.coins) on conflict (user_id) do nothing;
  if not found then return jsonb_build_object('show', false); end if;
  update public.imp_profiles set balance = coalesce(balance, 0) + g.coins where id = v_uid
    returning balance into v_bal;
  return jsonb_build_object('show', true, 'coins', g.coins, 'balance', v_bal, 'text', g.message);
end $function$;
