-- The code generator skipped only rooms that were still open, but the unique index covers every
-- room ever created. So a new room could draw the code of an ended room and fail to insert.
-- Now a code is only handed out when no room at all holds it.
create or replace function public.imp_new_code()
returns text
language plpgsql
security definer
set search_path to 'public'
as $function$
declare letters text := 'ABCDEFGHJKLMNPQRSTUVWXYZ'; c text; i int;
begin
  loop
    c := '';
    for i in 1..4 loop
      c := c || substr(letters, 1 + floor(random()*length(letters))::int, 1);
    end loop;
    exit when not exists (select 1 from public.imp_rooms where code = c);
  end loop;
  return c;
end $function$;
