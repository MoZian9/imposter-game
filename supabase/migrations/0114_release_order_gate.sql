-- The cutoff counts PUBLISHED RELEASES, not build numbers: build codes are not consecutive, so the
-- rule is "the latest published release, and the one published release before it". A test-only row
-- is marked is_public = false and counts for nothing - neither for admission nor for a reward.
--
-- A build that does not report its version is let in as PRE-TRANSITION COMPATIBILITY only: it is
-- unmeasurable, not approved. Once the two latest published releases both report their version the
-- gate can be switched on; until then it stays off.

alter table public.imp_releases add column if not exists is_public boolean not null default true;

create or replace function public.imp_room_admit(p_uid uuid, p_version integer)
returns jsonb language plpgsql stable security definer set search_path to 'public' as $f$
declare
  v_enabled boolean;
  v_rank int;
  v_latest int;
  v_prev int;
begin
  if p_uid is null then return jsonb_build_object('ok', false, 'reason', 'not_authenticated'); end if;
  if public.imp_is_version_exempt(p_uid) then return jsonb_build_object('ok', true, 'reason', 'exempt'); end if;
  select enabled into v_enabled from public.imp_version_gate where id = 1;
  if not coalesce(v_enabled, false) then return jsonb_build_object('ok', true, 'reason', 'gate_off'); end if;
  if p_version is null then
    return jsonb_build_object('ok', true, 'reason', 'pre_transition_no_version');
  end if;
  -- where this build sits among the published releases, newest first
  select r.rank, r.latest, r.prev into v_rank, v_latest, v_prev from (
    select version_code,
           row_number() over (order by version_code desc) as rank,
           first_value(version_code) over (order by version_code desc) as latest,
           lead(version_code) over (order by version_code desc) as prev
      from public.imp_releases
     where is_public
  ) r where r.version_code = p_version;
  if v_rank is null then
    return jsonb_build_object('ok', false, 'reason', 'update_required', 'not_public', true);
  end if;
  if v_rank <= 2 then
    return jsonb_build_object('ok', true, 'reason', 'current', 'rank', v_rank);
  end if;
  return jsonb_build_object('ok', false, 'reason', 'update_required',
                            'rank', v_rank, 'latest', v_latest, 'minimum', v_prev);
end $f$;

create or replace function public.imp_update_reward(p_version integer)
returns jsonb language plpgsql security definer set search_path to 'public' as $f$
declare
  v_uid  uuid := auth.uid();
  v_coins int := 40;
  v_ins  int := 0;
  v_bal  int;
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  -- only a published release pays: a test-only build earns nothing, and neither does a number
  -- nobody ever published
  if p_version is null or p_version < 1
     or not exists (select 1 from public.imp_releases where version_code = p_version and is_public) then
    return jsonb_build_object('paid', false, 'reason', 'unknown_version');
  end if;
  insert into public.imp_update_rewards (user_id, version_code, coins)
  values (v_uid, p_version, v_coins)
  on conflict (user_id, version_code) do nothing;
  get diagnostics v_ins = row_count;
  if v_ins = 0 then
    return jsonb_build_object('paid', false, 'reason', 'already_paid', 'coins', v_coins);
  end if;
  update public.imp_profiles set balance = coalesce(balance, 0) + v_coins
    where id = v_uid returning balance into v_bal;
  return jsonb_build_object('paid', true, 'coins', v_coins, 'balance', v_bal);
end $f$;

grant execute on function public.imp_room_admit(uuid, integer) to authenticated;
grant execute on function public.imp_update_reward(integer) to authenticated;
