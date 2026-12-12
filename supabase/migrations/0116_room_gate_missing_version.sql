-- The transition, stated exactly. Two separate switches, so the policy can move in order:
--   enabled         - the version cutoff runs at all
--   enforce_missing - a build that reports NO version is refused too
--
-- Before rollout: enabled = false            -> everything allowed, nothing changes.
-- Transition:     enabled = true,  missing off -> a version that is reported is judged; a build that
--                                                 reports nothing is let in (it cannot be measured,
--                                                 and the two latest releases are still rolling out).
-- Final:          enabled = true,  missing on  -> ordinary accounts must report a supported version;
--                                                 the two exempt accounts stay allowed either way.
--
-- Turning enforce_missing on is a manual step, taken only when BOTH of the two latest published
-- releases report their version. Nothing in this file switches either flag.

alter table public.imp_version_gate add column if not exists enforce_missing boolean not null default false;

create or replace function public.imp_room_admit(p_uid uuid, p_version integer)
returns jsonb language plpgsql stable security definer set search_path to 'public' as $f$
declare
  v_enabled boolean; v_missing boolean; v_rank int; v_latest int; v_prev int;
begin
  if p_uid is null then return jsonb_build_object('ok', false, 'reason', 'not_authenticated'); end if;
  if public.imp_is_version_exempt(p_uid) then return jsonb_build_object('ok', true, 'reason', 'exempt'); end if;
  select enabled, enforce_missing into v_enabled, v_missing from public.imp_version_gate where id = 1;
  if not coalesce(v_enabled, false) then return jsonb_build_object('ok', true, 'reason', 'gate_off'); end if;
  if p_version is null then
    if coalesce(v_missing, false) then
      return jsonb_build_object('ok', false, 'reason', 'update_required', 'missing', true);
    end if;
    return jsonb_build_object('ok', true, 'reason', 'pre_transition_no_version');
  end if;
  select r.rank, r.latest, r.prev into v_rank, v_latest, v_prev from (
    select version_code,
           row_number() over (order by version_code desc) as rank,
           first_value(version_code) over (order by version_code desc) as latest,
           lead(version_code) over (order by version_code desc) as prev
      from public.imp_releases where is_public
  ) r where r.version_code = p_version;
  if v_rank is null then
    return jsonb_build_object('ok', false, 'reason', 'update_required', 'not_public', true);
  end if;
  if v_rank <= 2 then return jsonb_build_object('ok', true, 'reason', 'current', 'rank', v_rank); end if;
  return jsonb_build_object('ok', false, 'reason', 'update_required',
                            'rank', v_rank, 'latest', v_latest, 'minimum', v_prev);
end $f$;

grant execute on function public.imp_room_admit(uuid, integer) to authenticated;
