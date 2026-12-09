-- 100 coins for installing a new version, once per version per player.
-- The grant is keyed on the version the app says it is running, and refused unless that version is
-- the newest published one, so tapping the card or relaunching the same build earns nothing.
create table if not exists public.imp_install_gifts(
  user_id uuid not null references auth.users(id) on delete cascade,
  version_code integer not null,
  amount integer not null default 100,
  granted_at timestamptz not null default now(),
  primary key (user_id, version_code)
);
alter table public.imp_install_gifts enable row level security;

create or replace function public.imp_version_gift(p_version_code integer) returns jsonb
language plpgsql security definer set search_path to 'public' as $fn$
declare
  v_uid uuid := auth.uid(); v_latest int; v_bal int; v_amount int := 100; v_row public.imp_install_gifts;
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  if p_version_code is null or p_version_code < 1 then raise exception 'bad_version'; end if;
  select max(version_code) into v_latest from public.imp_releases;
  if v_latest is not null and p_version_code < v_latest then
    return jsonb_build_object('granted', false, 'reason', 'old_version');
  end if;
  insert into public.imp_install_gifts(user_id, version_code, amount)
  values (v_uid, p_version_code, v_amount)
  on conflict (user_id, version_code) do nothing
  returning * into v_row;
  if v_row.user_id is null then
    return jsonb_build_object('granted', false, 'reason', 'already');
  end if;
  update public.imp_profiles set balance = balance + v_amount where id = v_uid returning balance into v_bal;
  return jsonb_build_object('granted', true, 'amount', v_amount, 'balance', coalesce(v_bal, 0));
end $fn$;
