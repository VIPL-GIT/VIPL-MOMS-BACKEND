-- A doctor can stop one medicine on a prescription. The pharmacy keeps the line (history) but refuses to dispense
-- any more of it.
ALTER TABLE pharmacy_prescription_items
    ADD COLUMN IF NOT EXISTS discontinued_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS discontinue_reason VARCHAR(500);
