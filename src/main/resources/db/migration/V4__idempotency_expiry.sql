-- V4: fencing token for idempotency claims, index for the cleanup job

ALTER TABLE idempotency_keys
    ADD COLUMN claim_token UUID;

CREATE INDEX idx_idempotency_keys_created_at
    ON idempotency_keys (created_at);