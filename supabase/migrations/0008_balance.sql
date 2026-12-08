-- Points are a balance on the player, not a per-room score: 100 at signup, moved by the server
-- on every scoring change, and still there next time they open the app.

alter table public.imp_profiles add column if not exists balance int not null default 100;
update public.imp_profiles set balance = 100 where balance is null;

create or replace function public.imp_balance_sync() returns trigger
language plpgsql security definer set search_path=public as $$
begin
  if new.score <> old.score then
    update public.imp_profiles set balance = balance + (new.score - old.score) where id = new.user_id;
  end if;
  return new;
end $$;

drop trigger if exists imp_players_balance on public.imp_players;
create trigger imp_players_balance after update of score on public.imp_players
for each row execute function public.imp_balance_sync();

create or replace function public.imp_profile() returns jsonb
language plpgsql security definer set search_path=public as $$
declare v_uid uuid := auth.uid(); v jsonb;
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  insert into public.imp_profiles(id, display_name) values (v_uid, '') on conflict (id) do nothing;
  select jsonb_build_object('id', v_uid, 'display_name', nullif(pr.display_name, ''), 'gender', pr.gender,
                            'avatar', pr.avatar, 'balance', pr.balance,
                            'email', u.email, 'created_at', u.created_at)
    into v from auth.users u left join public.imp_profiles pr on pr.id = u.id where u.id = v_uid;
  return v;
end $$;

create or replace function public.imp_balance() returns jsonb
language plpgsql security definer set search_path=public as $$
declare v_uid uuid := auth.uid(); v int;
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  select balance into v from public.imp_profiles where id = v_uid;
  return jsonb_build_object('balance', coalesce(v, 100));
end $$;

grant execute on function public.imp_balance() to authenticated;
