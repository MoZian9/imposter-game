-- Room admission by published version. Prepared and INERT: the gate row ships disabled, so nothing
-- is refused until the owner turns it on. The rule he confirmed on 12 December:
--   the latest published version, and one published update behind it, may join;
--   two published updates behind (or more) may not;
--   a build that does not report its version is never refused (the staged transition);
--   nobody already in a room is ever removed - this is only asked at the door;
--   the owner's account and Bimbo's account are exempt, by their account id on the server,
--   never by display name, badge, or anything the client says about itself.

create table if not exists public.imp_version_gate (
  id int primary key default 1,
  enabled boolean not null default false,
  note text
);
alter table public.imp_version_gate enable row level security;
insert into public.imp_version_gate (id, enabled, note)
values (1, false, 'off until both of the two latest releases report their version')
on conflict (id) do nothing;

create table if not exists public.imp_version_exempt (
  user_id uuid primary key,
  note text
);
alter table public.imp_version_exempt enable row level security;
insert into public.imp_version_exempt (user_id, note) values
  ('d295845e-e71e-4f0d-8d4f-846b4637a155', 'owner'),
  ('8807131a-719e-4045-842e-3f076a5006ac', 'owner brother')
on conflict (user_id) do nothing;

create or replace function public.imp_is_version_exempt(p_uid uuid)
returns boolean language sql stable security definer set search_path to 'public' as $f$
  select exists (select 1 from public.imp_version_exempt e where e.user_id = p_uid);
$f$;

create or replace function public.imp_room_admit(p_uid uuid, p_version integer)
returns jsonb language plpgsql stable security definer set search_path to 'public' as $f$
declare
  v_enabled boolean;
  v_latest int;
begin
  if p_uid is null then return jsonb_build_object('ok', false, 'reason', 'not_authenticated'); end if;
  -- the two exempt accounts, by id on the server
  if public.imp_is_version_exempt(p_uid) then return jsonb_build_object('ok', true, 'reason', 'exempt'); end if;
  select enabled into v_enabled from public.imp_version_gate where id = 1;
  if not coalesce(v_enabled, false) then return jsonb_build_object('ok', true, 'reason', 'gate_off'); end if;
  -- a build that does not say which version it is cannot be measured: it is let in
  if p_version is null then return jsonb_build_object('ok', true, 'reason', 'unknown_version'); end if;
  select max(version_code) into v_latest from public.imp_releases;
  if v_latest is null then return jsonb_build_object('ok', true, 'reason', 'no_release'); end if;
  if p_version >= v_latest - 1 then return jsonb_build_object('ok', true, 'reason', 'current'); end if;
  return jsonb_build_object('ok', false, 'reason', 'update_required', 'latest', v_latest, 'minimum', v_latest - 1);
end $f$;

grant execute on function public.imp_is_version_exempt(uuid) to authenticated;
grant execute on function public.imp_room_admit(uuid, integer) to authenticated;
