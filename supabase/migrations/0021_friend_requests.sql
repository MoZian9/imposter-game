-- 0021_friend_requests
-- Adding someone is a request, not an instant friendship: the other side sees "أضفه / تجاهل".
-- Adding back completes the friendship both ways. Blocking and unblocking clear requests too.

create table if not exists public.imp_friend_requests (
  from_id    uuid not null,
  to_id      uuid not null,
  created_at timestamptz not null default now(),
  primary key (from_id, to_id)
);

alter table public.imp_friend_requests enable row level security;
-- no policies on purpose: only the security-definer functions below touch this table

create or replace function public.imp_friend_add_by_id(p_user uuid)
returns jsonb
language plpgsql
security definer
set search_path to 'public'
as $$
declare v_uid uuid := auth.uid(); v_name text;
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  if p_user = v_uid then raise exception 'self_friend'; end if;
  select display_name into v_name from public.imp_profiles where id = p_user;
  if v_name is null then raise exception 'no_such_player'; end if;
  if public.imp_is_blocked(v_uid, p_user) then raise exception 'blocked_pair'; end if;
  if exists (select 1 from public.imp_friends where owner_id = v_uid and friend_id = p_user) then
    return jsonb_build_object('id', p_user, 'name', v_name, 'status', 'already');
  end if;
  -- he asked me first: adding back is the accept
  if exists (select 1 from public.imp_friend_requests where from_id = p_user and to_id = v_uid) then
    insert into public.imp_friends(owner_id, friend_id) values (v_uid, p_user) on conflict do nothing;
    insert into public.imp_friends(owner_id, friend_id) values (p_user, v_uid) on conflict do nothing;
    delete from public.imp_friend_requests
     where (from_id = p_user and to_id = v_uid) or (from_id = v_uid and to_id = p_user);
    return jsonb_build_object('id', p_user, 'name', v_name, 'status', 'friends');
  end if;
  insert into public.imp_friend_requests(from_id, to_id) values (v_uid, p_user) on conflict do nothing;
  return jsonb_build_object('id', p_user, 'name', v_name, 'status', 'requested');
end $$;

create or replace function public.imp_friend_add(p_name text)
returns jsonb
language plpgsql
security definer
set search_path to 'public'
as $$
declare v_uid uuid := auth.uid(); v_name text := trim(coalesce(p_name, '')); v_target uuid;
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  if length(v_name) < 2 then raise exception 'bad_name'; end if;
  select id into v_target from public.imp_profiles where lower(display_name) = lower(v_name) limit 1;
  if v_target is null then raise exception 'no_such_player'; end if;
  return public.imp_friend_add_by_id(v_target);
end $$;

-- The other side of a request: it goes away without a friendship.
create or replace function public.imp_friend_ignore(p_user uuid)
returns jsonb
language plpgsql
security definer
set search_path to 'public'
as $$
declare v_uid uuid := auth.uid();
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  delete from public.imp_friend_requests where from_id = p_user and to_id = v_uid;
  return jsonb_build_object('ignored', p_user);
end $$;

create or replace function public.imp_friends_list()
returns jsonb
language plpgsql
security definer
set search_path to 'public'
as $$
declare v_uid uuid := auth.uid(); v_bal int; v_name text; v_pid text;
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  perform public.imp_daily_claim();
  select balance, display_name into v_bal, v_name from public.imp_profiles where id = v_uid;
  select player_id into v_pid from public.imp_profiles where id = v_uid;
  return jsonb_build_object(
    'me', jsonb_build_object('id', v_uid, 'name', coalesce(v_name, ''), 'balance', coalesce(v_bal, 100), 'player_id', v_pid),
    'send_amount', 20,
    'daily_amount', 100,
    'daily_available', (select coalesce(daily_claimed_on, date '2000-01-01') < (now() at time zone 'Africa/Cairo')::date
                          from public.imp_profiles where id = v_uid),
    'friends', coalesce((
      select jsonb_agg(jsonb_build_object(
        'id', f.friend_id,
        'name', coalesce(pr.display_name, 'لاعب'),
        'avatar', pr.avatar,
        'player_id', pr.player_id,
        'last_sent_at', ls.at,
        'can_send', (ls.at is null or ls.at < now() - interval '24 hours') and coalesce(v_bal, 0) >= 20
      ) order by coalesce(pr.display_name, ''))
      from public.imp_friends f
      left join public.imp_profiles pr on pr.id = f.friend_id
      left join lateral (select max(s.sent_at) as at from public.imp_coin_sends s
                          where s.sender_id = v_uid and s.receiver_id = f.friend_id) ls on true
      where f.owner_id = v_uid
        and not public.imp_is_blocked(v_uid, f.friend_id)), '[]'::jsonb),
    'requests', coalesce((
      select jsonb_agg(jsonb_build_object(
        'id', r.from_id,
        'name', coalesce(pr.display_name, 'لاعب'),
        'avatar', pr.avatar,
        'player_id', pr.player_id,
        'created_at', r.created_at)
        order by r.created_at desc)
      from public.imp_friend_requests r
      left join public.imp_profiles pr on pr.id = r.from_id
      where r.to_id = v_uid
        and not public.imp_is_blocked(v_uid, r.from_id)), '[]'::jsonb),
    'blocked', coalesce((
      select jsonb_agg(jsonb_build_object(
        'id', b.blocked_id,
        'name', coalesce((select display_name from public.imp_profiles where id = b.blocked_id), 'لاعب'))
        order by b.created_at desc)
      from public.imp_blocks b where b.blocker_id = v_uid), '[]'::jsonb)
  );
end $$;

create or replace function public.imp_player_search(p_q text)
returns jsonb
language plpgsql
security definer
set search_path to 'public'
as $$
declare v_uid uuid := auth.uid(); v text := trim(coalesce(p_q, ''));
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  if length(v) < 2 then return '[]'::jsonb; end if;
  return coalesce((
    select jsonb_agg(jsonb_build_object(
      'id', pr.id,
      'name', pr.display_name,
      'player_id', pr.player_id,
      'avatar', pr.avatar,
      'is_friend', exists (select 1 from public.imp_friends f
                            where f.owner_id = v_uid and f.friend_id = pr.id),
      'requested', exists (select 1 from public.imp_friend_requests r
                            where r.from_id = v_uid and r.to_id = pr.id),
      'wants_me', exists (select 1 from public.imp_friend_requests r
                            where r.from_id = pr.id and r.to_id = v_uid),
      'blocked', public.imp_is_blocked(v_uid, pr.id)
    ) order by length(pr.display_name), pr.display_name)
    from (select * from public.imp_profiles
           where coalesce(display_name, '') <> ''
             and id <> v_uid
             and (display_name ilike '%' || v || '%' or coalesce(player_id,'') ilike '%' || upper(v) || '%')
           order by length(display_name)
           limit 20) pr
  ), '[]'::jsonb);
end $$;

create or replace function public.imp_friend_block(p_user uuid)
returns jsonb
language plpgsql
security definer
set search_path to 'public'
as $$
declare v_uid uuid := auth.uid();
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  if p_user = v_uid then raise exception 'self_friend'; end if;
  insert into public.imp_blocks(blocker_id, blocked_id) values (v_uid, p_user) on conflict do nothing;
  delete from public.imp_friends
   where (owner_id = v_uid and friend_id = p_user) or (owner_id = p_user and friend_id = v_uid);
  delete from public.imp_friend_requests
   where (from_id = v_uid and to_id = p_user) or (from_id = p_user and to_id = v_uid);
  return jsonb_build_object('blocked', p_user);
end $$;

create or replace function public.imp_friend_unblock(p_user uuid)
returns jsonb
language plpgsql
security definer
set search_path to 'public'
as $$
declare v_uid uuid := auth.uid();
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  delete from public.imp_blocks where blocker_id = v_uid and blocked_id = p_user;
  delete from public.imp_friends
   where (owner_id = v_uid and friend_id = p_user) or (owner_id = p_user and friend_id = v_uid);
  delete from public.imp_friend_requests
   where (from_id = v_uid and to_id = p_user) or (from_id = p_user and to_id = v_uid);
  return jsonb_build_object('unblocked', p_user);
end $$;
