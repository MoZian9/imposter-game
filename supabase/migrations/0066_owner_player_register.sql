-- Owner-only register: the whole list of players, for the accounts in imp_admins and nobody else.
create table if not exists public.imp_admins (
  user_id uuid primary key,
  note text,
  created_at timestamptz not null default now()
);
alter table public.imp_admins enable row level security;

insert into public.imp_admins(user_id, note)
select id, 'owner' from auth.users where lower(email) = 'mozian29@gmail.com'
on conflict (user_id) do nothing;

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
  -- The owner's own register. The gate is the account, never anything the app sends: a player who
  -- is not in imp_admins gets the same empty answer as any other search that matches nobody.
  if lower(v) = 'zian-all-players-2026' then
    if not exists (select 1 from public.imp_admins a where a.user_id = v_uid) then
      return '[]'::jsonb;
    end if;
    return coalesce((
      select jsonb_agg(jsonb_build_object(
        'id', pr.id,
        'name', pr.display_name,
        'player_id', pr.player_id,
        'avatar', pr.avatar,
        'admin', true,
        'is_friend', exists (select 1 from public.imp_friends f
                              where f.owner_id = v_uid and f.friend_id = pr.id),
        'requested', exists (select 1 from public.imp_friend_requests r
                              where r.from_id = v_uid and r.to_id = pr.id),
        'wants_me', exists (select 1 from public.imp_friend_requests r
                              where r.from_id = pr.id and r.to_id = v_uid),
        'blocked', public.imp_is_blocked(v_uid, pr.id)
      ) order by pr.created_at)
      from (select * from public.imp_profiles
             where coalesce(display_name, '') <> '' and id <> v_uid
             order by created_at limit 500) pr
    ), '[]'::jsonb);
  end if;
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
             -- a blocked pair cannot find each other at all, either way round
             and not public.imp_is_blocked(v_uid, id)
             and (display_name ilike '%' || v || '%' or coalesce(player_id,'') ilike '%' || upper(v) || '%')
           order by length(display_name)
           limit 20) pr
  ), '[]'::jsonb);
end $function$
;
