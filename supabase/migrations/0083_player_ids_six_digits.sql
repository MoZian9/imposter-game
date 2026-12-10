-- Player ids become six random digits, no letter prefix. Two are fixed by the owner: 290993 is his
-- own account, 100809 is 8imbo. Both are reserved, so the generator can never hand them out.
-- Nothing else references player_id (friends, invites, seats, coin sends all join on the account
-- uuid), so the only places that change are imp_profiles and the welcome binding.
-- Safe to run once: every update only touches a row that still has a Z-prefixed id.

create table if not exists public.imp_player_id_reserved (
  player_id text primary key,
  note text
);
alter table public.imp_player_id_reserved enable row level security;
insert into public.imp_player_id_reserved values ('290993', 'owner'), ('100809', '8imbo')
on conflict do nothing;

-- six digits, first digit never zero; drawn from a cryptographic source, not from random()
create or replace function public.imp_player_id_new() returns text
language plpgsql volatile security definer set search_path to 'public' as $fn$
declare v text; i int := 0;
begin
  loop
    v := (100000 + (('x' || substr(md5(gen_random_uuid()::text), 1, 8))::bit(32)::bigint % 900000))::text;
    exit when not exists (select 1 from public.imp_profiles where player_id = v)
          and not exists (select 1 from public.imp_player_id_reserved where player_id = v);
    i := i + 1;
    if i > 500 then raise exception 'no_free_player_id'; end if;
  end loop;
  return v;
end $fn$;

-- existing accounts: the two fixed ids by email, the rest by their old id
update public.imp_profiles p set player_id = '290993'
  from auth.users u where u.id = p.id and u.email = 'mozian29@gmail.com' and p.player_id like 'Z%';
update public.imp_profiles p set player_id = '100809'
  from auth.users u where u.id = p.id and u.email = 'xxxahmed9talalxxx@gmail.com' and p.player_id like 'Z%';
update public.imp_profiles set player_id = '523274' where upper(player_id) = 'Z290484';
update public.imp_profiles set player_id = '500173' where upper(player_id) = 'Z297555';
-- any Z id that appeared after the preview gets a fresh random one
update public.imp_profiles set player_id = public.imp_player_id_new() where player_id like 'Z%';

-- the welcome binding follows 8imbo to his new id
update public.imp_welcome_binds set key = '100809' where kind = 'player_id' and upper(key) = 'Z298676';

-- the owner's list-all search keyword loses the year
do $do$
declare d text;
begin
  select pg_get_functiondef('public.imp_player_search(text)'::regprocedure) into d;
  if position('zian-all-players-2026' in d) > 0 then
    execute replace(d, 'zian-all-players-2026', 'zian-all-players');
  end if;
end $do$;
