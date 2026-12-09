-- 0024_room_ended_status
-- The rooms table only accepts lobby / playing / ended, so the clock closes a room as 'ended'.

do $do$
declare d text;
begin
  select pg_get_functiondef(p.oid) into d
    from pg_proc p join pg_namespace n on n.oid = p.pronamespace
   where n.nspname = 'public' and p.proname = 'imp_tick';
  if d is not null and position('''finished''' in d) > 0 then
    d := replace(d, '''finished''', '''ended''');
    execute d;
  end if;
end $do$;
