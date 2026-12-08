-- V6: idempotency keys belong to a user; uniqueness is per user.
-- (accounts.user_id was added in V5)

-- Existing keys have no owner and expire within 24h anyway
DELETE FROM idempotency_keys;

ALTER TABLE idempotency_keys
    ADD COLUMN user_id BIGINT NOT NULL REFERENCES users (id);

-- Drop the old "key is globally unique" constraint. Its name differs between databases
-- created by Hibernate (before Flyway) and by V1, so look it up instead of hard-coding it.
DO $$
DECLARE
constraint_name text;
BEGIN
SELECT con.conname INTO constraint_name
FROM pg_constraint con
         JOIN pg_class rel ON rel.oid = con.conrelid
WHERE rel.relname = 'idempotency_keys'
  AND con.contype = 'u';

IF constraint_name IS NOT NULL THEN
        EXECUTE format('ALTER TABLE idempotency_keys DROP CONSTRAINT %I', constraint_name);
END IF;
END $$;

ALTER TABLE idempotency_keys
    ADD CONSTRAINT uq_idempotency_keys_user_key UNIQUE (user_id, idempotency_key);