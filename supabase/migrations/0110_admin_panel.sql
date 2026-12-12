-- The admin panel's server side: one table of operations, one entry point, one log written by the
-- entry point itself so a change can never happen without a line in the record.

create table if not exists public.imp_admin_log (
  id bigserial primary key,
  admin_id uuid not null,
  action text not null,
  target_id uuid,
  amount integer,
  reason text,
  detail jsonb not null default '{}'::jsonb,
  created_at timestamptz not null default now()
);
create index if not exists imp_admin_log_created_idx on public.imp_admin_log(created_at desc);
alter table public.imp_admin_log enable row level security;

-- The verification mark may be flipped by an admin, and only by an admin. The guard still refuses
-- every player: it asks the admin table, not a flag that came with the request.
create or replace function public.imp_guard_verified()
returns trigger language plpgsql set search_path to 'public' as $f$
declare v_role text := current_setting('request.jwt.claim.role', true);
begin
  if new.is_verified is distinct from old.is_verified
     and coalesce(v_role, '') = 'authenticated'
     and not public.imp_is_admin(auth.uid()) then
    raise exception 'not_allowed';
  end if;
  return new;
end $f$;

-- Every admin operation goes through here. Adding a new one is a new branch in this case and one
-- row in the app's action list - nothing else moves.
create or replace function public.imp_admin_do(
  p_action text,
  p_target uuid default null,
  p_amount integer default null,
  p_reason text default null,
  p_detail jsonb default '{}'::jsonb
) returns jsonb language plpgsql security definer set search_path to 'public' as $f$
declare
  v_admin uuid := auth.uid();
  v_reason text := btrim(coalesce(p_reason, ''));
  v_before int;
  v_after int;
  v_name text;
begin
  if v_admin is null then raise exception 'not_authenticated'; end if;
  if not public.imp_is_admin(v_admin) then raise exception 'not_admin'; end if;
  if v_reason = '' then raise exception 'reason_required'; end if;
  if p_target is null then raise exception 'no_such_player'; end if;
  select display_name into v_name from public.imp_profiles where id = p_target;
  if v_name is null then raise exception 'no_such_player'; end if;

  if p_action = 'coins' then
    if p_amount is null or p_amount = 0 then raise exception 'bad_amount'; end if;
    select balance into v_before from public.imp_profiles where id = p_target for update;
    v_after := coalesce(v_before, 0) + p_amount;
    if v_after < 0 then raise exception 'not_enough_coins'; end if;
    update public.imp_profiles set balance = v_after where id = p_target;
    insert into public.imp_admin_log(admin_id, action, target_id, amount, reason, detail)
      values (v_admin, 'coins', p_target, p_amount, v_reason, jsonb_build_object('before', v_before, 'after', v_after));
    return jsonb_build_object('ok', true, 'before', coalesce(v_before, 0), 'after', v_after);

  elsif p_action = 'verify' then
    update public.imp_profiles
       set is_verified = coalesce((p_detail->>'on')::boolean, false)
     where id = p_target;
    insert into public.imp_admin_log(admin_id, action, target_id, reason, detail)
      values (v_admin, 'verify', p_target, v_reason, jsonb_build_object('on', coalesce((p_detail->>'on')::boolean, false)));
    return jsonb_build_object('ok', true);

  else
    raise exception 'unknown_action';
  end if;
end $f$;

-- Any player in the game, by name or by the number a friend types: the admin searches everyone,
-- not only his own friends.
create or replace function public.imp_admin_search(p_query text)
returns jsonb language plpgsql security definer set search_path to 'public' as $f$
declare v_admin uuid := auth.uid(); v text := btrim(coalesce(p_query, ''));
begin
  if not public.imp_is_admin(v_admin) then raise exception 'not_admin'; end if;
  if length(v) < 2 then return '[]'::jsonb; end if;
  return coalesce((
    select jsonb_agg(jsonb_build_object('id', pr.id, 'name', pr.display_name, 'player_id', pr.player_id,
                                        'balance', pr.balance, 'verified', coalesce(pr.is_verified, false))
                      order by pr.display_name)
      from public.imp_profiles pr
     where pr.display_name ilike '%' || v || '%' or pr.player_id = v
     limit 20
  ), '[]'::jsonb);
end $f$;

create or replace function public.imp_admin_log_list()
returns jsonb language plpgsql security definer set search_path to 'public' as $f$
declare v_admin uuid := auth.uid();
begin
  if not public.imp_is_admin(v_admin) then raise exception 'not_admin'; end if;
  return coalesce((
    select jsonb_agg(jsonb_build_object(
        'id', l.id, 'action', l.action, 'amount', l.amount, 'reason', l.reason,
        'created_at', l.created_at, 'detail', l.detail,
        'admin', coalesce((select display_name from public.imp_profiles where id = l.admin_id), '—'),
        'target', coalesce((select display_name from public.imp_profiles where id = l.target_id), '—'))
      order by l.id desc)
      from (select * from public.imp_admin_log order by id desc limit 50) l
  ), '[]'::jsonb);
end $f$;

grant execute on function public.imp_admin_do(text, uuid, integer, text, jsonb) to authenticated;
grant execute on function public.imp_admin_search(text) to authenticated;
grant execute on function public.imp_admin_log_list() to authenticated;

-- The log is its own page in the app: newest first, twenty at a time, and it never loads the whole
-- record at once. A cursor on the id keeps paging stable while new rows arrive at the top.
create or replace function public.imp_admin_log_list(
  p_limit integer default 20, p_before bigint default null, p_action text default null, p_month text default null)
returns jsonb language plpgsql security definer set search_path to 'public' as $f$
declare v_admin uuid := auth.uid();
begin
  if not public.imp_is_admin(v_admin) then raise exception 'not_admin'; end if;
  return coalesce((
    select jsonb_agg(jsonb_build_object(
        'id', l.id, 'action', l.action, 'amount', l.amount, 'reason', l.reason,
        'created_at', l.created_at, 'detail', l.detail,
        'admin', coalesce((select display_name from public.imp_profiles where id = l.admin_id), '—'),
        'target', coalesce((select display_name from public.imp_profiles where id = l.target_id), '—'))
      order by l.id desc)
      from (select * from public.imp_admin_log l
             where (p_before is null or l.id < p_before)
               and (p_action is null or l.action = p_action)
               and (p_month is null or to_char(l.created_at, 'YYYY-MM') = p_month)
             order by l.id desc
             limit greatest(1, least(coalesce(p_limit, 20), 50))) l
  ), '[]'::jsonb);
end $f$;

-- The profile carries the admin flag, so the app knows whether to draw the panel at all. The flag is
-- the table's answer, computed here - the app never decides it.
create or replace function public.imp_profile()
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
declare v_uid uuid := auth.uid(); v jsonb; v_pic text;
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  perform public.imp_daily_claim();
  select nullif(u.raw_user_meta_data->>'avatar_url','') into v_pic from auth.users u where u.id = v_uid;
  insert into public.imp_profiles(id, display_name, avatar)
    values (v_uid, '', v_pic) on conflict (id) do nothing;
  if v_pic is not null then
    update public.imp_profiles set avatar = v_pic
     where id = v_uid
       and (avatar is null or avatar = '' or position(v_uid::text in avatar) = 0);
  end if;
  select jsonb_build_object('id', v_uid, 'display_name', pr.display_name, 'gender', pr.gender, 'avatar', pr.avatar,
                            'email', u.email, 'created_at', u.created_at, 'balance', pr.balance, 'player_id', pr.player_id,
                            'verified', coalesce(pr.is_verified, false),
                            'admin', public.imp_is_admin(v_uid))
    into v from auth.users u left join public.imp_profiles pr on pr.id = u.id where u.id = v_uid;
  return v;
end $function$;
