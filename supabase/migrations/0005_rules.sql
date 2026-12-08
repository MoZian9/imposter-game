-- Single place for the two rules still being decided. Nothing here is invented:
-- the values below are today's behaviour, and changing one row changes the game
-- without touching any function.
create table if not exists public.imp_rules (k text primary key, v int not null);

insert into public.imp_rules(k, v) values
  ('vote_grace_seconds', 30),            -- how long a non-voter is waited for when the grace is on
  ('no_vote_penalty', -10),              -- what a non-voter loses when the grace runs out
  ('vote_grace_enabled', 0),             -- 0 = voting is strictly mandatory, the round waits for everyone
  ('imposter_correct_guess_points', 20)  -- DECIDED by the owner: caught imposter who guesses right takes +20, wrong or no guess -20
on conflict (k) do nothing;

alter table public.imp_rules enable row level security;
revoke all on public.imp_rules from anon, authenticated;

create or replace function public.imp_rule(p text) returns int
language sql stable security definer set search_path=public as $$
  select coalesce((select v from public.imp_rules where k = p), 0);
$$;
