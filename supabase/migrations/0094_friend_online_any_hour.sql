-- "A friend is on" is no longer a night-time notice: it fires whenever a friend opens the game.
-- The 12:00-24:00 window stays only on «اتحدى صحابك» (imp_notify_comeback).
create or replace function public.imp_friend_opened(p_friend uuid) returns int
language plpgsql security definer set search_path to 'public' as $f$
declare
  v_count int := 0;
  r record;
  v_names text[];
  v_body text;
  v_win interval;
begin
  if p_friend is null then return 0; end if;
  select friend_online_window into v_win from public.imp_push_settings where id = 1;
  v_win := coalesce(v_win, interval '3 minutes');

  for r in
    select t.user_id
      from (select distinct user_id from public.imp_push_tokens) t
      join public.imp_profiles pr on pr.id = t.user_id and pr.friend_online_on
      join public.imp_friends f on f.owner_id = t.user_id and f.friend_id = p_friend
      left join public.imp_presence p on p.user_id = t.user_id
     where coalesce(p.last_seen, 'epoch'::timestamptz) < now() - v_win
  loop
    select array_agg(pr.display_name order by pr.display_name) into v_names
      from public.imp_friends f
      join public.imp_presence fp on fp.user_id = f.friend_id
      join public.imp_profiles pr on pr.id = f.friend_id
     where f.owner_id = r.user_id
       and fp.last_seen > now() - v_win;
    if v_names is null or coalesce(array_length(v_names, 1), 0) = 0 then continue; end if;
    v_body := case when array_length(v_names, 1) = 1
      then 'صاحبك ' || v_names[1] || ' فاتح دلوقتي لو عايز تلعب معاه'
      else 'عندك أكتر من صاحب فاتح، ادخل العب معاهم' end;
    perform public.imp_push_notify(r.user_id, 'friend_online', 'صحابك بيلعبوا', v_body);
    v_count := v_count + 1;
  end loop;
  return v_count;
end $f$;

revoke all on function public.imp_friend_opened(uuid) from public, anon, authenticated;
