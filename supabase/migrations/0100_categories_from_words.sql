-- The categories are whatever words actually exist, so the app never has to be rebuilt to add or
-- remove one. Names and counts only: the words themselves stay on the server until a round draws.
create or replace function public.imp_categories() returns jsonb
language sql stable security definer set search_path to 'public' as $f$
  select coalesce(jsonb_agg(jsonb_build_object('name', c.category, 'words', c.n) order by c.n desc, c.category), '[]'::jsonb)
  from (
    select category, count(*)::int as n
    from public.imp_words
    where coalesce(btrim(category), '') <> ''
    group by category
    having count(*) > 0
  ) c;
$f$;

revoke all on function public.imp_categories() from public;
grant execute on function public.imp_categories() to anon, authenticated;
