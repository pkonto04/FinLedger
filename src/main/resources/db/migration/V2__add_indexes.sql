-- V2: indexes for the two lookups the app actually does

-- GET /api/accounts/{id}/transactions (filter by account, newest first)
CREATE INDEX idx_transactions_account_created
    ON transactions (account_id, created_at DESC);

-- Finding both legs of a transfer
CREATE INDEX idx_transactions_transfer_ref
    ON transactions (transfer_reference_id);