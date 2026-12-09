-- His rule: nationality does not matter, being extremely famous in Egypt does. The legends he named
-- come back, and the singers everyone in Egypt knows from 1990 on come back with them.
insert into public.imp_words(category, word) values
  ('مطربين', 'صباح'), ('مطربين', 'فيروز'), ('مطربين', 'فريد الأطرش'),
  ('مطربين', 'نانسي عجرم'), ('مطربين', 'إليسا'), ('مطربين', 'راغب علامة'),
  ('مطربين', 'وائل كفوري'), ('مطربين', 'كاظم الساهر')
on conflict (category, word) do nothing;
