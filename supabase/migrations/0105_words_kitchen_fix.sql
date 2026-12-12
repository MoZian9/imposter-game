-- Two corrections to 0104:
--   1. the words carried over from the old «حاجات في البيت» that are kitchen tools belong in
--      «حاجات في المطبخ» (the owner's instruction).
--   2. the old «حاجات كهربائية» rows were never removed: the six words that were kept had already
--      been inserted into «أجهزة كهربائية», so the old category was left holding a copy of them.
update public.imp_words set category = 'حاجات في المطبخ'
 where category = 'حاجات في البيت'
   and word in ('بوتاجاز', 'ترمس', 'براد شاي', 'ملعقة', 'شوكة', 'صينية');

delete from public.imp_words where category = 'حاجات كهربائية';
