-- The broadcast: one message the owner writes inside the game, pushed to every phone and shown again
-- in a popup the next time each player opens it, once per message.

insert into public.imp_admins(user_id, note)
values ('8807131a-719e-4045-842e-3f076a5006ac', 'admin')
on conflict (user_id) do nothing;

create table if not exists public.imp_announcements (
  id bigserial primary key,
  title text,
  body text not null,
  sent_by uuid,
  created_at timestamptz not null default now(),
  pushed_at timestamptz
);
alter table public.imp_announcements enable row level security;

create table if not exists public.imp_announcement_seen (
  announcement_id bigint not null references public.imp_announcements(id) on delete cascade,
  user_id uuid not null references auth.users(id) on delete cascade,
  seen_at timestamptz not null default now(),
  primary key (announcement_id, user_id)
);
alter table public.imp_announcement_seen enable row level security;

create or replace function public.imp_is_admin(p_uid uuid default auth.uid())
returns boolean language sql stable security definer set search_path to 'public' as $f$
  select exists (select 1 from public.imp_admins a where a.user_id = coalesce(p_uid, auth.uid()));
$f$;

-- Who may send: the table, never anything the app sends with the request.
create or replace function public.imp_announcement_send(p_title text, p_body text)
returns jsonb language plpgsql security definer set search_path to 'public' as $f$
declare v_uid uuid := auth.uid(); v_body text; v_title text; v_id bigint; v_n int := 0;
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  if not public.imp_is_admin(v_uid) then raise exception 'not_admin'; end if;
  v_body := btrim(coalesce(p_body, ''));
  if v_body = '' then raise exception 'empty_message'; end if;
  v_title := nullif(btrim(coalesce(p_title, '')), '');
  insert into public.imp_announcements(title, body, sent_by)
    values (v_title, v_body, v_uid) returning id into v_id;
  -- one notice per player who has a phone registered, through the same outbox the rest of the
  -- game uses, so the sender keeps its single delivery path and its single retry
  insert into public.imp_push_outbox(user_id, kind, title, body, data)
  select distinct t.user_id, 'news', coalesce(v_title, 'Imposter'), v_body,
         jsonb_build_object('announcement_id', v_id)
    from public.imp_push_tokens t;
  get diagnostics v_n = row_count;
  update public.imp_announcements set pushed_at = now() where id = v_id;
  return jsonb_build_object('id', v_id, 'recipients', v_n);
end $f$;

-- What this player has not seen yet, newest first. The app shows the newest one and marks it.
create or replace function public.imp_announcements_pending()
returns jsonb language plpgsql security definer set search_path to 'public' as $f$
declare v_uid uuid := auth.uid();
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  return coalesce((
    select jsonb_agg(jsonb_build_object('id', a.id, 'title', a.title, 'body', a.body,
                                        'created_at', a.created_at) order by a.id desc)
      from public.imp_announcements a
     where not exists (select 1 from public.imp_announcement_seen s
                        where s.announcement_id = a.id and s.user_id = v_uid)
       and a.created_at > now() - interval '30 days'
  ), '[]'::jsonb);
end $f$;

create or replace function public.imp_announcement_seen(p_id bigint)
returns jsonb language plpgsql security definer set search_path to 'public' as $f$
declare v_uid uuid := auth.uid();
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  insert into public.imp_announcement_seen(announcement_id, user_id)
    values (p_id, v_uid) on conflict do nothing;
  return jsonb_build_object('ok', true);
end $f$;

-- The admin screen's own history: the last twenty, with who sent them.
create or replace function public.imp_announcements_history()
returns jsonb language plpgsql security definer set search_path to 'public' as $f$
declare v_uid uuid := auth.uid();
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  if not public.imp_is_admin(v_uid) then raise exception 'not_admin'; end if;
  return coalesce((
    select jsonb_agg(jsonb_build_object('id', a.id, 'title', a.title, 'body', a.body,
        'created_at', a.created_at,
        'by', coalesce((select display_name from public.imp_profiles where id = a.sent_by), '—'),
        'seen', (select count(*) from public.imp_announcement_seen s where s.announcement_id = a.id))
      order by a.id desc)
      from (select * from public.imp_announcements order by id desc limit 20) a
  ), '[]'::jsonb);
end $f$;

grant execute on function public.imp_is_admin(uuid) to authenticated;
grant execute on function public.imp_announcement_send(text, text) to authenticated;
grant execute on function public.imp_announcements_pending() to authenticated;
grant execute on function public.imp_announcement_seen(bigint) to authenticated;
grant execute on function public.imp_announcements_history() to authenticated;
