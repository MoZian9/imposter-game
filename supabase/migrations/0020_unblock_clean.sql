-- 0020_unblock_clean
-- Blocking already deletes both friendship rows; unblocking now guarantees it as well, so a
-- person who was blocked and then released is never left as a friend, whatever state the rows
-- were in. The search already returns him again once the block row is gone.
create or replace function public.imp_friend_unblock(p_user uuid)
returns jsonb
language plpgsql
security definer
set search_path to 'public'
as $$
declare v_uid uuid := auth.uid();
begin
  if v_uid is null then raise exception 'not_authenticated'; end if;
  delete from public.imp_blocks where blocker_id = v_uid and blocked_id = p_user;
  delete from public.imp_friends
   where (owner_id = v_uid and friend_id = p_user) or (owner_id = p_user and friend_id = v_uid);
  return jsonb_build_object('unblocked', p_user);
end $$;
