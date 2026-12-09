-- 0030: one loss number for every way a player loses: a wrong vote, a failed guess, leaving, and
-- being dropped after going silent. It is the same rule row, so the numbers can never drift apart.

do $do$
declare d text;
begin
  select pg_get_functiondef(p.oid) into d from pg_proc p join pg_namespace n on n.oid = p.pronamespace
   where n.nspname = 'public' and p.proname = 'imp_resolve';
  if d is not null then
    d := replace(d, 'then public.imp_rule(''imposter_correct_guess_points'') else -20 end;',
                    'then public.imp_rule(''imposter_correct_guess_points'') else -public.imp_rule(''round_loss_points'') end;');
    d := replace(d, 'then 20 else -20 end;', 'then 20 else -public.imp_rule(''round_loss_points'') end;');
    execute d;
  end if;
  select pg_get_functiondef(p.oid) into d from pg_proc p join pg_namespace n on n.oid = p.pronamespace
   where n.nspname = 'public' and p.proname = 'imp_tick';
  if d is not null then
    d := replace(d, 'set is_active = false, score = score - 20 where room_id = p_room and user_id = v_out',
                    'set is_active = false, score = score - public.imp_rule(''round_loss_points'') where room_id = p_room and user_id = v_out');
    execute d;
  end if;
end $do$;
