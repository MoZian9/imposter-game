-- A word does not come back to the same players for a long while.
create table if not exists public.imp_seen (
  user_id uuid not null,
  category text not null,
  word text not null,
  seen_at timestamptz not null default now(),
  primary key (user_id, category, word)
);
create index if not exists imp_seen_user_idx on public.imp_seen(user_id, seen_at desc);
alter table public.imp_seen enable row level security;

CREATE OR REPLACE FUNCTION public.imp_next_round(p_room uuid)
 RETURNS uuid
 LANGUAGE plpgsql
 SECURITY DEFINER
 SET search_path TO 'public'
AS $function$
declare
  r public.imp_rooms; w public.imp_words; v_order uuid[]; v_num int; v_rid uuid;
  v_set uuid[]; v_need int; v_count int; v_players uuid[];
begin
  select * into r from public.imp_rooms where id = p_room for update;
  -- anything still open belongs to the round that just ended
  update public.imp_rounds set phase = 'result',
    result = coalesce(result, jsonb_build_object('reason', 'next_round'))
   where room_id = p_room and phase <> 'result';
  select count(*) into v_count from public.imp_players where room_id = p_room and is_active;
  select coalesce(array_agg(u), '{}') into v_set from unnest(coalesce(r.imposter_ids, '{}')) u
    join public.imp_players pl on pl.room_id = p_room and pl.user_id = u and pl.is_active;
  v_need := least(greatest(coalesce(r.imposter_count, 1), 1), public.imp_imposter_limit(v_count));
  if coalesce(array_length(v_set, 1), 0) = 0 then
    select array_agg(user_id) into v_set from (
      select user_id from public.imp_players where room_id = p_room and is_active order by random() limit v_need) z;
  elsif coalesce(array_length(v_set, 1), 0) > v_need then
    v_set := v_set[1:v_need];
  end if;
  update public.imp_rooms set imposter_ids = v_set, imposter_count = v_need,
    vote_requested_at = null, vote_requested_by = null where id = p_room;
  -- The same players must not meet the same word twice in a row: a word any of them saw in the
  -- last seven days is skipped. If that leaves nothing the window shrinks until a word is found,
  -- so a round always starts and the rule is "as far as possible", never "no word".
  select coalesce(array_agg(user_id), '{}') into v_players
    from public.imp_players where room_id = p_room and is_active;
  select * into w from public.imp_words iw
   where (coalesce(cardinality(r.categories), 0) = 0 or iw.category = any(r.categories))
     and not exists (select 1 from public.imp_seen s where s.user_id = any(v_players)
                      and s.category = iw.category and s.word = iw.word
                      and s.seen_at > now() - interval '7 days')
   order by random() limit 1;
  if w.word is null then
    select * into w from public.imp_words iw
     where (coalesce(cardinality(r.categories), 0) = 0 or iw.category = any(r.categories))
       and not exists (select 1 from public.imp_seen s where s.user_id = any(v_players)
                        and s.category = iw.category and s.word = iw.word
                        and s.seen_at > now() - interval '24 hours')
     order by random() limit 1;
  end if;
  if w.word is null then
    select * into w from public.imp_words iw
     where (coalesce(cardinality(r.categories), 0) = 0 or iw.category = any(r.categories))
       and not exists (select 1 from public.imp_seen s where s.user_id = any(v_players)
                        and s.category = iw.category and s.word = iw.word
                        and s.seen_at > now() - interval '2 hours')
     order by random() limit 1;
  end if;
  if w.word is null then
    select * into w from public.imp_words
     where coalesce(cardinality(r.categories), 0) = 0 or category = any(r.categories)
     order by random() limit 1;
  end if;
  select array_agg(user_id order by random()) into v_order from public.imp_players where room_id = p_room and is_active;
  select coalesce(max(number), 0) + 1 into v_num from public.imp_rounds where room_id = p_room;
  insert into public.imp_rounds(room_id, number, phase, phase_ends_at, turn_order, imposter_id, imposter_ids)
  values (p_room, v_num, 'card', now() + interval '15 seconds', v_order, v_set[1], v_set) returning id into v_rid;
  insert into public.imp_round_secrets(round_id, word, category) values (v_rid, w.word, w.category);
  -- who has now seen it, so the next room these players open cannot hand it to them again
  insert into public.imp_seen(user_id, category, word, seen_at)
    select u, w.category, w.word, now() from unnest(v_players) u
    on conflict (user_id, category, word) do update set seen_at = now();
  return v_rid;
end $function$
;
