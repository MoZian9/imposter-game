-- Approved: the twelve names that are not Egyptian singers leave the singer list, and four places
-- that not everybody in Egypt knows are swapped for ones everybody knows.
delete from public.imp_words where category = 'مطربين' and word in
  ('إليسا', 'راغب علامة', 'صباح', 'نانسي عجرم', 'نجاح سلام', 'وائل كفوري', 'فيروز',
   'ميادة الحناوي', 'كاظم الساهر', 'طلال مداح', 'بليغ حمدي', 'عمر خيرت');
insert into public.imp_words(category, word) values
  ('مطربين', 'شادية'), ('مطربين', 'ليلى مراد'), ('مطربين', 'محمد عبد المطلب'),
  ('مطربين', 'هدى سلطان'), ('مطربين', 'محمد ثروت'), ('مطربين', 'أحمد جمال'), ('مطربين', 'محمد عاطف')
on conflict (category, word) do nothing;

delete from public.imp_words where category = 'أماكن' and word in
  ('نويبع', 'وادي الريان', 'راس سدر', 'بحيرة قارون');
insert into public.imp_words(category, word) values
  ('أماكن', 'حديقة الأزهر'), ('أماكن', 'كوبري ٦ أكتوبر'), ('أماكن', 'ميدان رمسيس'), ('أماكن', 'حديقة الحيوان')
on conflict (category, word) do nothing;
