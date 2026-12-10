-- A deleted account leaves a record behind, and that record has a lifetime.
--
-- The account itself is gone the moment he deletes it: auth.users goes, the profile cascades with
-- it, and nothing of it is restored if the same email or the same Google account signs up again.
-- That signup is a brand-new user with a brand-new random id, because the old one no longer exists.
--
-- What stays for seven days is the snapshot: the profile row and the counts that were attached to
-- it, kept so a "who was this / what happened to it" question can be answered inside the week.
-- After seven days the snapshot is purged from the database. What survives the purge is only the
-- tombstone: the lowercased email (or the Google identity's email) and the deletion date. That is
-- what stops a returning person colliding with an account that is being recorded, and it holds no
-- name, no player id, no balance and no room.

alter table public.imp_deleted_accounts
  add column if not exists email_norm  text,
  add column if not exists snapshot    jsonb,
  add column if not exists purge_after timestamptz not null default (now() + interval '7 days'),
  add column if not exists purged_at   timestamptz;

update public.imp_deleted_accounts
   set email_norm = lower(trim(email))
 where email_norm is null and email is not null;

create index if not exists imp_deleted_accounts_email_idx on public.imp_deleted_accounts(email_norm);

create or replace function public.imp_delete_account()
returns jsonb
language plpgsql security definer set search_path to 'public'
as $function$
declare v_uid uuid := auth.uid(); v_pid text; v_name text; v_mail text; v_bal int;
        v_rooms int := 0; v_snap jsonb;
begin
  if v_uid is null then raise exception 'not_signed_in' using errcode = '28000'; end if;
  select player_id, display_name, balance into v_pid, v_name, v_bal from public.imp_profiles where id = v_uid;
  select email into v_mail from auth.users where id = v_uid;
  select count(*) into v_rooms from public.imp_rooms where owner_id = v_uid;

  v_snap := jsonb_build_object(
    'profile', (select to_jsonb(p) from public.imp_profiles p where p.id = v_uid),
    'rooms', v_rooms,
    'messages', (select count(*) from public.imp_messages where user_id = v_uid),
    'coin_sends', (select count(*) from public.imp_coin_sends where sender_id = v_uid or receiver_id = v_uid),
    'friends', (select count(*) from public.imp_friends where owner_id = v_uid));

  -- the record of the deletion, written first so it survives whatever happens next
  insert into public.imp_deleted_accounts
    (user_id, email, email_norm, display_name, player_id, balance, rooms, snapshot, purge_after)
  values (v_uid, v_mail, lower(trim(v_mail)), v_name, v_pid, v_bal, v_rooms, v_snap, now() + interval '7 days');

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

  return jsonb_build_object('deleted', true, 'player_id', v_pid, 'rooms', v_rooms,
                            'purge_after', (select purge_after from public.imp_deleted_accounts
                                             where user_id = v_uid order by id desc limit 1));
end $function$;

-- Runs from the app's own traffic (imp_daily_claim is called on every open) and from cron when it
-- is available, so the seven days are kept without anybody remembering to do it.
create or replace function public.imp_purge_deleted_accounts()
returns int
language plpgsql security definer set search_path to 'public'
as $fn$
declare v_n int;
begin
  update public.imp_deleted_accounts
     set snapshot = null, display_name = null, player_id = null, balance = null, rooms = null,
         user_id = null, purged_at = now()
   where purge_after < now() and purged_at is null;
  get diagnostics v_n = row_count;
  return v_n;
end $fn$;

revoke all on function public.imp_purge_deleted_accounts() from public;
grant execute on function public.imp_purge_deleted_accounts() to authenticated;
