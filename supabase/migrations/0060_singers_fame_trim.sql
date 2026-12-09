-- Same test everywhere: extremely famous in Egypt today, or nothing. These older names are known to
-- an older generation but a player today would be stuck, so they go. In their place, six singers
-- everyone in Egypt knows from the 1990s on, whatever their passport says.
delete from public.imp_words
 where category = 'مطربين'
   and word in ('أحمد فؤاد حسن','سوزان عطية','نادية مصطفى','شريفة فاضل','حنان ماضي','سمير الإسكندراني','عماد عبد الحليم');

insert into public.imp_words(category, word) values
  ('مطربين','أصالة نصري'), ('مطربين','صابر الرباعي'), ('مطربين','فضل شاكر'),
  ('مطربين','حسين الجسمي'), ('مطربين','رامي عياش'), ('مطربين','سامو زين')
on conflict (category, word) do nothing;
