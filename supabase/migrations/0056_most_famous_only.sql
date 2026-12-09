-- Only the names the whole country knows. The count is allowed to fall.
delete from public.imp_words where category = 'مطربين' and word in
  ('حورية حسن', 'سمير سرور', 'فايدة كامل', 'عايدة الشاعر', 'فاتن فريد', 'عزة بلبع', 'سعاد محمد');

delete from public.imp_words where category = 'أماكن' and word in
  ('بنها', 'سوهاج', 'أسيوط', 'المنيا', 'رأس البر', 'طابا', 'جبل موسى', 'ترام الرمل');

delete from public.imp_words where category = 'أكل وشرب' and word in
  ('بسكويت', 'فشار', 'جيلاتي', 'بيصارة', 'ممبار', 'فطير مشلتت', 'سوبيا', 'بلح');
