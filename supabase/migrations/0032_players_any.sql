-- 0032: no upper cap on the headcount he types. Only the imposter options stop at five.

alter table public.imp_rooms drop constraint if exists imp_rooms_max_players_chk;
alter table public.imp_rooms add constraint imp_rooms_max_players_chk check (max_players >= 1);

do $do$
declare d text;
begin
  select pg_get_functiondef(p.oid) into d from pg_proc p join pg_namespace n on n.oid = p.pronamespace
   where n.nspname = 'public' and p.proname = 'imp_create_room';
  if d is not null then
    d := replace(d, 'if p_max_players < 1 or p_max_players > 20 then raise exception ''bad_max''; end if;',
                    'if p_max_players < 1 then raise exception ''bad_max''; end if;');
    execute d;
  end if;
  select pg_get_functiondef(p.oid) into d from pg_proc p join pg_namespace n on n.oid = p.pronamespace
   where n.nspname = 'public' and p.proname = 'imp_join_room';
  if d is not null then
    d := replace(d, 'if v_count >= 12 and not exists', 'if v_count >= v_room.max_players and not exists');
    execute d;
  end if;
end $do$;
