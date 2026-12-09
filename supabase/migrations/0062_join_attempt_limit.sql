-- Five wrong room passwords in five minutes and the join stops answering for that player.
create table if not exists public.imp_join_attempts (
  id bigserial primary key,
  user_id uuid not null,
  at timestamptz not null default now()
);
create index if not exists imp_join_attempts_user_idx on public.imp_join_attempts(user_id, at desc);
alter table public.imp_join_attempts enable row level security;

CREATE OR REPLACE FUNCTION public.imp_join_room(p_code text, p_password text DEFAULT NULL::text)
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
  if v_room.password_hash is not null then
    if p_password is null or crypt(p_password, v_room.password_hash) <> v_room.password_hash then
      insert into public.imp_join_attempts(user_id) values (v_uid);
      raise exception 'wrong_password';
    end if;
  end if;
  select count(*) into v_count from public.imp_players where room_id = v_room.id;
  if v_count >= v_room.max_players and not exists (select 1 from public.imp_players where room_id = v_room.id and user_id = v_uid) then
    raise exception 'room_full';
  end if;
  insert into public.imp_players(room_id, user_id, is_active, last_seen)
  values (v_room.id, v_uid, true, now())
  on conflict (room_id, user_id) do update set is_active = true, last_seen = now();
  return jsonb_build_object('room_id', v_room.id, 'code', v_room.code);
end $function$
;
