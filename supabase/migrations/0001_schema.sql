-- Imposter game: schema. Everything is prefixed imp_ and lives beside the old
-- (empty) tables of the earlier attempt, so nothing of his is dropped.
create extension if not exists pgcrypto;

create table if not exists public.imp_profiles (
  id uuid primary key references auth.users(id) on delete cascade,
  display_name text not null,
  gender text check (gender in ('male','female')),
  avatar text,
  created_at timestamptz not null default now()
);

create table if not exists public.imp_words (
  id bigserial primary key,
  category text not null,
  word text not null,
  unique (category, word)
);

create table if not exists public.imp_phrases (
  id bigserial primary key,
  text text not null
);

create table if not exists public.imp_blocked (
  word text primary key
);

create table if not exists public.imp_rooms (
  id uuid primary key default gen_random_uuid(),
  code text not null unique,
  name text not null,
  owner_id uuid not null references auth.users(id) on delete cascade,
  mode text not null check (mode in ('together','remote')),
  round_seconds int not null check (round_seconds between 300 and 7200),
  password_hash text,
  is_public boolean not null default false,
  status text not null default 'lobby' check (status in ('lobby','playing','ended')),
  paused_at timestamptz,
  paused_by uuid,
  hint_category boolean not null default true,
  created_at timestamptz not null default now()
);

create table if not exists public.imp_players (
  room_id uuid not null references public.imp_rooms(id) on delete cascade,
  user_id uuid not null references auth.users(id) on delete cascade,
  score int not null default 0,
  is_active boolean not null default true,
  joined_at timestamptz not null default now(),
  last_seen timestamptz not null default now(),
  primary key (room_id, user_id)
);

create table if not exists public.imp_rounds (
  id uuid primary key default gen_random_uuid(),
  room_id uuid not null references public.imp_rooms(id) on delete cascade,
  number int not null,
  phase text not null default 'card' check (phase in ('card','turns','voting','guess','result')),
  phase_ends_at timestamptz not null default now(),
  turn_order uuid[] not null,
  turn_index int not null default 0,
  turn_ends_at timestamptz,
  imposter_id uuid not null,
  caught boolean,
  guess text,
  guess_correct boolean,
  result jsonb,
  created_at timestamptz not null default now(),
  unique (room_id, number)
);

create table if not exists public.imp_round_secrets (
  round_id uuid primary key references public.imp_rounds(id) on delete cascade,
  word text not null,
  category text not null
);

create table if not exists public.imp_votes (
  round_id uuid not null references public.imp_rounds(id) on delete cascade,
  voter_id uuid not null,
  target_id uuid not null,
  created_at timestamptz not null default now(),
  primary key (round_id, voter_id)
);

create table if not exists public.imp_answers (
  round_id uuid not null references public.imp_rounds(id) on delete cascade,
  user_id uuid not null,
  turn_index int not null,
  text text not null,
  created_at timestamptz not null default now(),
  primary key (round_id, user_id)
);

create table if not exists public.imp_early (
  round_id uuid not null references public.imp_rounds(id) on delete cascade,
  user_id uuid not null,
  primary key (round_id, user_id)
);

create table if not exists public.imp_messages (
  id bigserial primary key,
  room_id uuid not null references public.imp_rooms(id) on delete cascade,
  user_id uuid not null,
  text text not null,
  created_at timestamptz not null default now()
);

create index if not exists imp_rounds_room_idx on public.imp_rounds(room_id, number desc);
create index if not exists imp_players_room_idx on public.imp_players(room_id);
create index if not exists imp_rooms_public_idx on public.imp_rooms(is_public, status);

do $$
declare t text;
begin
  foreach t in array array['imp_profiles','imp_words','imp_phrases','imp_blocked','imp_rooms','imp_players','imp_rounds','imp_round_secrets','imp_votes','imp_answers','imp_early','imp_messages'] loop
    execute format('alter table public.%I enable row level security', t);
    execute format('revoke all on public.%I from anon, authenticated', t);
  end loop;
end $$;
