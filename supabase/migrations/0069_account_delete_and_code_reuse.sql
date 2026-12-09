-- A room code belongs to a live room only. The moment a room ends, its code is free to be handed
-- out again; ended rooms stay in the table as history, so the code is unique only among live rooms.
alter table public.imp_rooms drop constraint if exists imp_rooms_code_key;
drop index if exists public.imp_rooms_code_live;
create unique index imp_rooms_code_live on public.imp_rooms (code) where status <> 'ended';

create or replace function public.imp_new_code()
returns text
language plpgsql
security definer
set search_path to 'public'
as $function$
declare letters text := 'ABCDEFGHJKLMNPQRSTUVWXYZ'; c text; i int;
begin
  loop
    c := '';
    for i in 1..4 loop
      c := c || substr(letters, 1 + floor(random()*length(letters))::int, 1);
    end loop;
    exit when not exists (select 1 from public.imp_rooms where code = c and status <> 'ended');
  end loop;
  return c;
end $function$;

-- Deleting your own account for good: the account goes, everything inside it goes, and its player
-- id returns to the pool the id generator draws from, so it can be handed to someone else.
create or replace function public.imp_delete_account()
returns jsonb
language plpgsql
security definer
set search_path to 'public'
as $function$
declare v_uid uuid := auth.uid(); v_pid text; v_rooms int := 0;
begin
  if v_uid is null then raise exception 'not_signed_in' using errcode = '28000'; end if;
  select player_id into v_pid from public.imp_profiles where id = v_uid;

  -- tables with no foreign key onto auth.users: nothing cascades into them
  delete from public.imp_answers where user_id = v_uid;
  delete from public.imp_votes where voter_id = v_uid or target_id = v_uid;
  delete from public.imp_messages where user_id = v_uid;
  delete from public.imp_join_attempts where user_id = v_uid;
  delete from public.imp_welcome where user_id = v_uid;
  delete from public.imp_seen where user_id = v_uid;
  delete from public.imp_install_gifts where user_id = v_uid;
  delete from public.imp_friend_requests where from_id = v_uid or to_id = v_uid;
  delete from public.imp_early where user_id = v_uid;
  delete from public.imp_contact where user_id = v_uid;

  -- his rooms go with him, and every seat, message and round inside them
  select count(*) into v_rooms from public.imp_rooms where owner_id = v_uid;
  delete from public.imp_rooms where owner_id = v_uid;

  -- the account row itself; profile, friends, blocks, coin history and seats cascade from it
  delete from auth.users where id = v_uid;

  return jsonb_build_object('deleted', true, 'player_id', v_pid, 'rooms', v_rooms);
end $function$;

grant execute on function public.imp_delete_account() to authenticated;
