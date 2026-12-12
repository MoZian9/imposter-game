-- Room entry asks the version gate at the door, and only at the door.
-- The old entry points stay exactly as they were for clients that do not report a version:
-- they pass null, which the gate treats as pre-transition compatibility (allowed), not approval.
-- Nothing is enforced until imp_version_gate.enabled is switched on.

create or replace function public.imp_require_version(p_version integer)
returns void language plpgsql stable security definer set search_path to 'public' as $f$
declare r jsonb;
begin
  r := public.imp_room_admit(auth.uid(), p_version);
  if not coalesce((r->>'ok')::boolean, false) then
    raise exception '%', coalesce(r->>'reason', 'update_required');
  end if;
end $f$;;

CREATE OR REPLACE FUNCTION public.imp_create_room_v(p_name text, p_mode text, p_round_seconds integer, p_password text DEFAULT NULL::text, p_is_public boolean DEFAULT false, p_max_players integer DEFAULT 12, p_imposter_count integer DEFAULT 1, p_categories text[] DEFAULT NULL::text[], p_version integer DEFAULT NULL::integer)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public', 'extensions'
AS $function$
declare
  v_uid uuid := auth.uid();
  v_room public.imp_rooms;
  v_imp int;
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  perform public.imp_require_version(p_version);
  if p_mode not in ('together','remote') then raise exception 'bad_mode'; end if;
  if p_round_seconds < 60 or p_round_seconds > 7200 then raise exception 'bad_duration'; end if;
  if p_max_players < 1 then raise exception 'bad_max'; end if;
  v_imp := least(greatest(coalesce(p_imposter_count, 1), 1), public.imp_imposter_limit(p_max_players));
  if exists (select 1 from public.imp_players p join public.imp_rounds rd on rd.room_id = p.room_id
             where p.user_id = v_uid and rd.phase <> 'result') then
    raise exception 'already_in_game';
  end if;
  insert into public.imp_rooms(code, name, owner_id, mode, round_seconds, password_hash, is_public, max_players, imposter_count, categories)
  values (public.imp_new_code(), coalesce(nullif(trim(p_name),''),'روم'),
          v_uid, p_mode, p_round_seconds,
          case when p_password is null or trim(p_password) = '' then null
               else crypt(p_password, gen_salt('bf')) end,
          coalesce(p_is_public, false), p_max_players, v_imp,
          nullif(p_categories, '{}'::text[]))
  returning * into v_room;
  insert into public.imp_players(room_id, user_id) values (v_room.id, v_uid);
  return jsonb_build_object('room_id', v_room.id, 'code', v_room.code, 'max_players', v_room.max_players,
                            'imposter_count', v_room.imposter_count,
                            'imposter_limit', public.imp_imposter_limit(p_max_players),
                            'categories', to_jsonb(coalesce(v_room.categories, '{}'::text[])));
end $function$;

create or replace function public.imp_create_room(p_name text, p_mode text, p_round_seconds integer, p_password text DEFAULT NULL::text, p_is_public boolean DEFAULT false, p_max_players integer DEFAULT 12, p_imposter_count integer DEFAULT 1, p_categories text[] DEFAULT NULL::text[])
returns jsonb language sql security definer set search_path to 'public' as $f$
  select public.imp_create_room_v(p_name, p_mode, p_round_seconds, p_password, p_is_public, p_max_players, p_imposter_count, p_categories, null);
$f$;;

CREATE OR REPLACE FUNCTION public.imp_join_room_v(p_code text, p_password text DEFAULT NULL::text, p_version integer DEFAULT NULL::integer)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public', 'extensions'
AS $function$
declare
  v_uid uuid := auth.uid();
  v_room public.imp_rooms;
  v_count int;
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  perform public.imp_require_version(p_version);
  delete from public.imp_join_attempts where at < now() - interval '1 hour';
  select * into v_room from public.imp_rooms
    where code = upper(trim(coalesce(p_code,''))) and status <> 'ended'
    order by created_at desc limit 1;
  if v_room.id is null then raise exception 'room_not_found'; end if;
  if v_room.status = 'lobby' and coalesce(public.imp_room_last_active(v_room.id) < now() - interval '15 minutes', true) then
    update public.imp_rooms set status = 'ended' where id = v_room.id;
    raise exception 'room_expired';
  end if;
  -- five wrong passwords inside five minutes and the door stops answering, per player
  if (select count(*) from public.imp_join_attempts a
       where a.user_id = v_uid and a.at > now() - interval '5 minutes') >= 5 then
    raise exception 'wait_five';
  end if;
  -- A wrong password is recorded and then handed back as an answer rather than raised: raising
  -- would roll the record back with it, and the record is what makes the limit work.
  if v_room.password_hash is not null
     and (p_password is null or crypt(p_password, v_room.password_hash) <> v_room.password_hash) then
    insert into public.imp_join_attempts(user_id) values (v_uid);
    return jsonb_build_object('error', 'wrong_password');
  end if;
  select count(*) into v_count from public.imp_players where room_id = v_room.id;
  if v_count >= v_room.max_players and not exists (select 1 from public.imp_players where room_id = v_room.id and user_id = v_uid) then
    raise exception 'room_full';
  end if;
  insert into public.imp_players(room_id, user_id, is_active, last_seen)
  values (v_room.id, v_uid, true, now())
  on conflict (room_id, user_id) do update set is_active = true, last_seen = now();
  return jsonb_build_object('room_id', v_room.id, 'code', v_room.code);
end $function$;

create or replace function public.imp_join_room(p_code text, p_password text DEFAULT NULL::text)
returns jsonb language sql security definer set search_path to 'public' as $f$
  select public.imp_join_room_v(p_code, p_password, null);
$f$;;

CREATE OR REPLACE FUNCTION public.imp_invite_answer_v(p_id bigint, p_accept boolean, p_version integer DEFAULT NULL::integer)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
declare v_uid uuid := auth.uid(); v_inv public.imp_invites; v_room public.imp_rooms; v_count int;
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  select * into v_inv from public.imp_invites where id = p_id and to_id = v_uid and status = 'pending';
  if v_inv.id is null then return jsonb_build_object('error','gone'); end if;
  if not p_accept then
    update public.imp_invites set status = 'declined', answered_at = now() where id = v_inv.id;
    return jsonb_build_object('ok', true, 'declined', true);
  end if;
  perform public.imp_require_version(p_version);
  select * into v_room from public.imp_rooms where id = v_inv.room_id;
  if v_room.id is null or v_room.status = 'ended' then
    update public.imp_invites set status = 'cancelled', answered_at = now() where id = v_inv.id;
    return jsonb_build_object('error','room_gone');
  end if;
  if exists (select 1 from public.imp_players p join public.imp_rooms r on r.id = p.room_id
              where p.user_id = v_uid and r.id <> v_inv.room_id and r.status in ('lobby','playing')
                and p.is_active and p.last_seen > now() - interval '10 minutes') then
    return jsonb_build_object('error','in_room');
  end if;
  select count(*) into v_count from public.imp_players where room_id = v_room.id;
  if v_count >= v_room.max_players
     and not exists (select 1 from public.imp_players where room_id = v_room.id and user_id = v_uid) then
    return jsonb_build_object('error','room_full');
  end if;
  insert into public.imp_players (room_id, user_id, is_active, last_seen)
  values (v_room.id, v_uid, true, now())
  on conflict (room_id, user_id) do update set is_active = true, last_seen = now();
  update public.imp_invites set status = 'accepted', answered_at = now() where id = v_inv.id;
  return jsonb_build_object('ok', true, 'room_id', v_room.id, 'code', v_room.code);
end $function$;

create or replace function public.imp_invite_answer(p_id bigint, p_accept boolean)
returns jsonb language sql security definer set search_path to 'public' as $f$
  select public.imp_invite_answer_v(p_id, p_accept, null);
$f$;;
