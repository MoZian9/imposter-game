-- Two rooms open on the same code is a door with two locks: the join picks one at random. The
-- generator already retries, but nothing stopped a race from writing the same code twice. Ended
-- rooms are left out, so a code frees up the moment its room closes.
create unique index if not exists imp_rooms_active_code_uniq
  on public.imp_rooms (upper(code))
  where status <> 'ended';
