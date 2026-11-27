-- Phase 9: stock transfers between pharmacy stores of the same hospital. A transfer writes a TRANSFER_OUT row on
-- the source batch and a TRANSFER_IN row on the destination batch, both referencing the same transfer id.
ALTER TABLE stock_transactions DROP CONSTRAINT IF EXISTS ck_stock_transactions_transaction_type;
ALTER TABLE stock_transactions ADD CONSTRAINT ck_stock_transactions_transaction_type CHECK (transaction_type IN
    ('RECEIPT', 'DISPENSE', 'RETURN', 'ADJUSTMENT_IN', 'ADJUSTMENT_OUT', 'EXPIRY_WRITE_OFF', 'TRANSFER_OUT', 'TRANSFER_IN'));
CREATE INDEX IF NOT EXISTS idx_stock_transactions_reference ON stock_transactions (reference_type, reference_id);
