-- 0027: a send where every friend is refused answers with who was refused and why, instead of one
-- flat error. Only an empty list is an error now.

create or replace function public.imp_coin_send(p_users uuid[])
returns jsonb
language plpgsql
security definer
set search_path to 'public'
as $$
declare
  v_uid uuid := auth.uid();
  v_target uuid;
  v_ok uuid[] := '{}';
  v_skipped jsonb := '[]'::jsonb;
  v_n int; v_bal int;
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  perform public.imp_daily_claim();
  if p_users is null or coalesce(array_length(p_users, 1), 0) = 0 then raise exception 'nothing_to_send'; end if;
  foreach v_target in array p_users loop
    if v_target = v_uid then
      v_skipped := v_skipped || jsonb_build_array(jsonb_build_object('id', v_target, 'reason', 'self'));
    elsif not exists (select 1 from public.imp_friends where owner_id = v_uid and friend_id = v_target) then
      v_skipped := v_skipped || jsonb_build_array(jsonb_build_object('id', v_target, 'reason', 'not_friend'));
    elsif public.imp_is_blocked(v_uid, v_target) then
      v_skipped := v_skipped || jsonb_build_array(jsonb_build_object('id', v_target, 'reason', 'blocked'));
    elsif exists (select 1 from public.imp_coin_sends
                   where sender_id = v_uid and receiver_id = v_target
                     and sent_at > now() - interval '24 hours') then
      v_skipped := v_skipped || jsonb_build_array(jsonb_build_object('id', v_target, 'reason', 'wait'));
    else
      v_ok := v_ok || v_target;
    end if;
  end loop;
  v_n := coalesce(array_length(v_ok, 1), 0);
  if v_n = 0 then
    select balance into v_bal from public.imp_profiles where id = v_uid;
    return jsonb_build_object('sent', 0, 'amount', 20, 'total', 0, 'balance', coalesce(v_bal, 0), 'skipped', v_skipped);
  end if;
  -- a gift: nothing leaves the sender, the receiver goes up by 20
  insert into public.imp_coin_sends(sender_id, receiver_id, amount)
    select v_uid, u, 20 from unnest(v_ok) u;
  update public.imp_profiles set balance = balance + 20 where id = any(v_ok);
  select balance into v_bal from public.imp_profiles where id = v_uid;
  return jsonb_build_object('sent', v_n, 'amount', 20, 'total', 0, 'balance', coalesce(v_bal, 0), 'skipped', v_skipped);
end $$;
