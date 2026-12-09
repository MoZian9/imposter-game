-- A message from a player to the developer. The address it goes to lives only in the server's
-- secret, never in the app and never in this table.
create table if not exists public.imp_contact (
  id bigserial primary key,
  user_id uuid not null,
  name text not null,
  phone text not null,
  body text not null,
  created_at timestamptz not null default now(),
  delivered boolean not null default false,
  delivered_at timestamptz
);
create index if not exists imp_contact_user_idx on public.imp_contact(user_id, created_at desc);
alter table public.imp_contact enable row level security;

create or replace function public.imp_contact_send(p_name text, p_phone text, p_body text)
returns jsonb
language plpgsql security definer set search_path to 'public' as $fn$
declare
  v_uid uuid := auth.uid(); v_name text; v_phone text; v_body text;
  v_hour int; v_day int; v_id bigint;
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  v_name := btrim(coalesce(p_name, ''));
  v_phone := btrim(coalesce(p_phone, ''));
  v_body := btrim(coalesce(p_body, ''));
  if char_length(v_name) < 2 then raise exception 'name_short'; end if;
  if char_length(v_name) > 60 then raise exception 'name_long'; end if;
  -- a phone number is digits, a plus, spaces or dashes, and nothing else
  if v_phone !~ '^[0-9+ -]{6,20}$' then raise exception 'phone_bad'; end if;
  if char_length(v_body) < 5 then raise exception 'body_short'; end if;
  if char_length(v_body) > 2000 then raise exception 'body_long'; end if;
  -- one player cannot flood him: three an hour and ten a day
  select count(*) into v_hour from public.imp_contact
    where user_id = v_uid and created_at > now() - interval '1 hour';
  if v_hour >= 3 then raise exception 'too_many'; end if;
  select count(*) into v_day from public.imp_contact
    where user_id = v_uid and created_at > now() - interval '1 day';
  if v_day >= 10 then raise exception 'too_many'; end if;
  insert into public.imp_contact(user_id, name, phone, body) values (v_uid, v_name, v_phone, v_body)
    returning id into v_id;
  return jsonb_build_object('ok', true, 'id', v_id);
end $fn$;
