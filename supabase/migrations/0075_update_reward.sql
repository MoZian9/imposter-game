-- 40 coins for each update, once per account per version, decided on the server so it cannot be farmed.
create table if not exists public.imp_update_rewards (
  user_id      uuid not null references auth.users(id) on delete cascade,
  version_code int  not null,
  coins        int  not null default 40,
  created_at   timestamptz not null default now(),
  primary key (user_id, version_code)
);
alter table public.imp_update_rewards enable row level security;

create or replace function public.imp_update_reward(p_version int)
returns jsonb
language plpgsql security definer set search_path to 'public'
as $fn$
declare
  v_uid  uuid := auth.uid();
  v_coins int := 40;
  v_ins  int := 0;
  v_bal  int;
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  -- a build that was never released pays nothing, so the number cannot be invented upwards
  if p_version is null or p_version < 1
     or not exists (select 1 from public.imp_releases where version_code >= p_version) then
    return jsonb_build_object('paid', false, 'reason', 'unknown_version');
  end if;
  -- the grant row is the lock: a second report of the same version inserts nothing
  insert into public.imp_update_rewards (user_id, version_code, coins)
  values (v_uid, p_version, v_coins)
  on conflict (user_id, version_code) do nothing;
  get diagnostics v_ins = row_count;
  if v_ins = 0 then
    return jsonb_build_object('paid', false, 'reason', 'already_paid');
  end if;
  update public.imp_profiles set balance = coalesce(balance, 0) + v_coins
    where id = v_uid returning balance into v_bal;
  return jsonb_build_object('paid', true, 'coins', v_coins, 'balance', v_bal);
end $fn$;

revoke all on function public.imp_update_reward(int) from public;
grant execute on function public.imp_update_reward(int) to authenticated;
