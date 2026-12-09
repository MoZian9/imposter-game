-- Approved: three food and drink entries out, three in, and one electrical swap.
delete from public.imp_words where category = 'أكل وشرب' and word in ('بلالين', 'قهوة تركي', 'شكشوكة');
insert into public.imp_words(category, word) values
  ('أكل وشرب', 'قهوة'), ('أكل وشرب', 'بابا غنوج'), ('أكل وشرب', 'بلح')
on conflict (category, word) do nothing;

delete from public.imp_words where category = 'حاجات كهربائية' and word = 'بروجيكتور';
insert into public.imp_words(category, word) values ('حاجات كهربائية', 'ريموت')
on conflict (category, word) do nothing;
