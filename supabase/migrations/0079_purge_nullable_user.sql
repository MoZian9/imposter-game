-- The purge nulls the old uuid along with the rest of the snapshot data, so the column has to accept
-- a null after the seven days. The tombstone that survives is the lowercased email and the date.
alter table public.imp_deleted_accounts alter column user_id drop not null;
