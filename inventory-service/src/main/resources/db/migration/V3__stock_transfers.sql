-- Phase 9: stock transfers between inventory stores of the same hospital. Each batch moved writes a TRANSFER_OUT
-- movement in the source store and a TRANSFER_IN movement in the destination store with the same transfer id.
ALTER TABLE stock_movements DROP CONSTRAINT IF EXISTS ck_stock_movements_movement_type;
ALTER TABLE stock_movements ADD CONSTRAINT ck_stock_movements_movement_type CHECK (movement_type IN
    ('RECEIPT', 'ISSUE', 'ADJUSTMENT_IN', 'ADJUSTMENT_OUT', 'RETURN', 'EXPIRY_WRITE_OFF', 'TRANSFER_OUT', 'TRANSFER_IN'));
CREATE INDEX IF NOT EXISTS idx_stock_movements_reference ON stock_movements (reference_type, reference_id);
