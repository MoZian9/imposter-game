-- Preset chat phrases, rewritten in plain Egyptian Arabic and split by the moment they belong to.
-- The room only ever receives the five that match the phase it is in.

alter table public.imp_phrases add column if not exists moment text not null default 'talk';
alter table public.imp_phrases drop constraint if exists imp_phrases_moment_chk;
alter table public.imp_phrases add constraint imp_phrases_moment_chk check (moment in ('talk','vote','result'));

create or replace function public.imp_moment_of(p_phase text) returns text
language sql immutable as $$
  select case
    when p_phase = 'voting' then 'vote'
    when p_phase in ('guess','result') then 'result'
    else 'talk'
  end
$$;

delete from public.imp_phrases;

insert into public.imp_phrases(text, moment) values
  ('الكلمة سهلة أوي','talk'),
  ('مش فاهم حاجة','talk'),
  ('استنى عليّا','talk'),
  ('دورك إنت','talk'),
  ('إيه الكلام ده؟','talk'),
  ('يلا نصوّت','vote'),
  ('أنا بريء والله','vote'),
  ('مش أنا','vote'),
  ('ركزوا شوية','vote'),
  ('أنا مش مقتنع','vote'),
  ('قلتلكم','result'),
  ('كنت حاسس','result'),
  ('معلش المرة الجاية','result'),
  ('ألف مبروك','result'),
  ('لعبناها صح','result');
