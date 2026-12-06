-- V3: link reversal entries back to the transfer they undo

ALTER TABLE transactions
    ADD COLUMN reverses_transfer_reference_id UUID;

CREATE INDEX idx_transactions_reverses_ref
    ON transactions (reverses_transfer_reference_id);