-- A gift that comes from outside the game: it is written to a row, a push tells the player, and the
-- app claims it when the notification is tapped (or the next time it opens, so a gift is never lost
-- if the push never lands). The welcome gift is untouched and stays exactly as it was.

create table if not exists public.imp_gifts (
  id bigint generated always as identity primary key,
  user_id uuid not null references auth.users(id) on delete cascade,
  coins integer not null default 0 check (coins >= 0),
  message text not null,
  note text,
  created_at timestamptz not null default now(),
  claimed_at timestamptz
);

-- the claim always looks for the oldest unclaimed row of one player
create index if not exists imp_gifts_unclaimed
  on public.imp_gifts (user_id, id) where claimed_at is null;

alter table public.imp_gifts enable row level security;
-- No policy at all, deliberately: the app never reads or writes this table. The two functions below
-- are the only doors, so a gift can only be created by the owner and only claimed by its player.

-- Claim the oldest unclaimed gift for the signed-in player. Answers the same shape as
-- imp_welcome_claim so the app can show both with one piece of code.
create or replace function public.imp_gift_claim()
returns jsonb
language plpgsql
security definer
set search_path to 'public'
as $function$
declare
  v_uid uuid := auth.uid();
  g     public.imp_gifts;
  v_bal int;
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;

  select * into g from public.imp_gifts
   where user_id = v_uid and claimed_at is null
   order by id
   limit 1;
  if g.id is null then return jsonb_build_object('show', false); end if;

  -- the update is the lock: a double tap, or two devices, and only one of them gets the coins
  update public.imp_gifts set claimed_at = now()
   where id = g.id and claimed_at is null
   returning * into g;
  if g.id is null then return jsonb_build_object('show', false); end if;

  if g.coins > 0 then
    update public.imp_profiles set balance = coalesce(balance, 0) + g.coins
     where id = v_uid
     returning balance into v_bal;
  else
    select balance into v_bal from public.imp_profiles where id = v_uid;
  end if;

  return jsonb_build_object(
    'show', true,
    'gift', g.id,
    'coins', g.coins,
    'balance', coalesce(v_bal, 0),
    'text', g.message
  );
end $function$;

revoke all on function public.imp_gift_claim() from public, anon;
grant execute on function public.imp_gift_claim() to authenticated;

-- Write a gift for one player. Owner only: it is how he sends something to an account by name.
-- The push is sent separately (the app is not involved in this call).
create or replace function public.imp_gift_send(p_player text, p_coins integer, p_message text)
returns jsonb
language plpgsql
security definer
set search_path to 'public'
as $function$
declare
  v_uid  uuid := auth.uid();
  v_target public.imp_profiles;
  v_id   bigint;
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  if not exists (select 1 from public.imp_admins where user_id = v_uid) then
    raise exception 'owner_only';
  end if;
  if coalesce(trim(p_message), '') = '' then raise exception 'message_required'; end if;
  if p_coins is null or p_coins < 0 then raise exception 'bad_coins'; end if;

  select * into v_target from public.imp_profiles
   where lower(display_name) = lower(trim(p_player)) or player_id = trim(p_player)
   limit 1;
  if v_target.id is null then raise exception 'player_not_found'; end if;

  insert into public.imp_gifts (user_id, coins, message, note)
  values (v_target.id, coalesce(p_coins, 0), p_message, 'owner')
  returning id into v_id;

  return jsonb_build_object(
    'gift', v_id,
    'user_id', v_target.id,
    'display_name', v_target.display_name,
    'player_id', v_target.player_id,
    'coins', coalesce(p_coins, 0)
  );
end $function$;

revoke all on function public.imp_gift_send(text, integer, text) from public, anon;
grant execute on function public.imp_gift_send(text, integer, text) to authenticated;
