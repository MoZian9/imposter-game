-- The reason is a note, not a gate: an admin action goes through without one, and the log row keeps
-- a null reason. Everything else stays as it was - who did what, to whom, by how much, and when.

CREATE OR REPLACE FUNCTION public.imp_admin_do(p_action text, p_target uuid DEFAULT NULL::uuid, p_amount integer DEFAULT NULL::integer, p_reason text DEFAULT NULL::text, p_detail jsonb DEFAULT '{}'::jsonb)
 RETURNS jsonb
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
declare
  v_admin uuid := auth.uid();
  v_reason text := btrim(coalesce(p_reason, ''));
  v_before int;
  v_after int;
  v_name text;
begin
  if v_admin is null then raise exception 'not_authenticated'; end if;
  if not public.imp_is_admin(v_admin) then raise exception 'not_admin'; end if;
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
      values (v_admin, 'coins', p_target, p_amount, nullif(v_reason, ''), jsonb_build_object('before', v_before, 'after', v_after));
    return jsonb_build_object('ok', true, 'before', coalesce(v_before, 0), 'after', v_after);

  elsif p_action = 'verify' then
    update public.imp_profiles
       set is_verified = coalesce((p_detail->>'on')::boolean, false)
     where id = p_target;
    insert into public.imp_admin_log(admin_id, action, target_id, reason, detail)
      values (v_admin, 'verify', p_target, nullif(v_reason, ''), jsonb_build_object('on', coalesce((p_detail->>'on')::boolean, false)));
    return jsonb_build_object('ok', true);

  else
    raise exception 'unknown_action';
  end if;
end $function$

grant execute on function public.imp_admin_do(text, uuid, integer, text, jsonb) to authenticated;
