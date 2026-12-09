-- The owner cut these categories for good: they are questions, challenges and situations, not
-- things you can describe in a word or a sentence. Removed from the live list; the entries are
-- kept in the migration history (0043) so nothing is lost.
delete from public.imp_words
 where category in ('مواقف مصرية', 'أسئلة وتفكير', 'تحديات اجتماعية');
