-- 0019_player_id.sql
-- Every player has a short public id: Z29 and four digits. His own is Z292929; everybody
-- else gets four random digits that are never reused while that id is taken.

alter table public.imp_profiles add column if not exists player_id text;
create unique index if not exists imp_profiles_player_id_uniq
  on public.imp_profiles (player_id) where player_id is not null;

create or replace function public.imp_player_id_new() returns text
language plpgsql volatile security definer set search_path to 'public' as $fn$
declare v text; i int := 0;
begin
  loop
    v := 'Z29' || lpad((floor(random() * 10000))::int::text, 4, '0');
    exit when not exists (select 1 from public.imp_profiles where player_id = v);
    i := i + 1;
    if i > 500 then raise exception 'no_free_player_id'; end if;
  end loop;
  return v;
end $fn$;

-- Every row that exists gets an id, and the owner's own row gets the one he asked for.
update public.imp_profiles set player_id = public.imp_player_id_new()
 where player_id is null
   and id <> coalesce((select id from auth.users where email = 'mozian29@gmail.com'), '00000000-0000-0000-0000-000000000000'::uuid);
update public.imp_profiles set player_id = 'Z292929'
 where id = (select id from auth.users where email = 'mozian29@gmail.com');

-- Anything created from now on is stamped before it lands.
create or replace function public.imp_profiles_player_id() returns trigger
language plpgsql security definer set search_path to 'public' as $fn$
begin
  if new.player_id is null then new.player_id := public.imp_player_id_new(); end if;
  return new;
end $fn$;
drop trigger if exists imp_profiles_player_id on public.imp_profiles;
create trigger imp_profiles_player_id before insert on public.imp_profiles
for each row execute function public.imp_profiles_player_id();

CREATE OR REPLACE FUNCTION public.imp_profile()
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
  -- The Google picture wins when there is nothing saved, or when what is saved is
  -- not the player's own picture (a stale link from another account, for example).
  -- A picture the player picked themselves always lives in their own folder.
  if v_pic is not null then
    update public.imp_profiles set avatar = v_pic
     where id = v_uid
       and (avatar is null or avatar = '' or position(v_uid::text in avatar) = 0);
  end if;
  select jsonb_build_object('id', v_uid, 'display_name', pr.display_name, 'gender', pr.gender, 'avatar', pr.avatar,
                            'email', u.email, 'created_at', u.created_at, 'balance', pr.balance, 'player_id', pr.player_id)
    into v from auth.users u left join public.imp_profiles pr on pr.id = u.id where u.id = v_uid;
  return v;
end $function$;

CREATE OR REPLACE FUNCTION public.imp_friends_list()
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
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
    'blocked', coalesce((
      select jsonb_agg(jsonb_build_object(
        'id', b.blocked_id,
        'name', coalesce((select display_name from public.imp_profiles where id = b.blocked_id), 'لاعب'))
        order by b.created_at desc)
      from public.imp_blocks b where b.blocker_id = v_uid), '[]'::jsonb)
  );
end $function$;

CREATE OR REPLACE FUNCTION public.imp_player_search(p_q text)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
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
      'blocked', public.imp_is_blocked(v_uid, pr.id)
    ) order by length(pr.display_name), pr.display_name)
    from (select * from public.imp_profiles
           where coalesce(display_name, '') <> ''
             and id <> v_uid
             and (display_name ilike '%' || v || '%' or coalesce(player_id,'') ilike '%' || upper(v) || '%')
           order by length(display_name)
           limit 20) pr
  ), '[]'::jsonb);
end $function$;
