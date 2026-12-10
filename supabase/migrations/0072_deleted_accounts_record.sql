-- A deleted account used to leave nothing behind, so a question like "who registered today" could
-- not be answered after the fact. This keeps one row per deletion: who it was, when, and what the
-- player id was, written before anything is removed.
create table if not exists public.imp_deleted_accounts (
  id           bigserial primary key,
  user_id      uuid        not null,
  email        text,
  display_name text,
  player_id    text,
  balance      int,
  rooms        int,
  deleted_at   timestamptz not null default now()
);
alter table public.imp_deleted_accounts enable row level security;

create or replace function public.imp_delete_account()
returns jsonb
language plpgsql
security definer
set search_path to 'public'
as $function$
declare v_uid uuid := auth.uid(); v_pid text; v_name text; v_mail text; v_bal int; v_rooms int := 0;
begin
  if v_uid is null then raise exception 'not_signed_in' using errcode = '28000'; end if;
  select player_id, display_name, balance into v_pid, v_name, v_bal from public.imp_profiles where id = v_uid;
  select email into v_mail from auth.users where id = v_uid;
  select count(*) into v_rooms from public.imp_rooms where owner_id = v_uid;

  -- the record of the deletion, written first so it survives whatever happens next
  insert into public.imp_deleted_accounts (user_id, email, display_name, player_id, balance, rooms)
  values (v_uid, v_mail, v_name, v_pid, v_bal, v_rooms);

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

  delete from public.imp_rooms where owner_id = v_uid;
  delete from auth.users where id = v_uid;

  return jsonb_build_object('deleted', true, 'player_id', v_pid, 'rooms', v_rooms);
end $function$;

grant execute on function public.imp_delete_account() to authenticated;
