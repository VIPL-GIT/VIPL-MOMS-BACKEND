-- Phase 6 relationship integrity. NOT VALID: enforced for every new or changed row from now on, without failing
-- the migration on a database that already holds orphans. Find any with docs/RELATIONSHIP_INTEGRITY.md, repair,
-- then run ALTER TABLE ... VALIDATE CONSTRAINT ... (takes only a SHARE UPDATE EXCLUSIVE lock).

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'fk_ledger_entry_invoice') THEN
        ALTER TABLE ledger_entries ADD CONSTRAINT fk_ledger_entry_invoice FOREIGN KEY (invoice_id) REFERENCES invoices(id) NOT VALID;
    END IF;
END $$;
CREATE INDEX IF NOT EXISTS idx_ledger_entries_invoice_id ON ledger_entries (invoice_id) WHERE invoice_id IS NOT NULL;

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'fk_charge_reversal_of') THEN
        ALTER TABLE charges ADD CONSTRAINT fk_charge_reversal_of FOREIGN KEY (reversal_of_id) REFERENCES charges(id) NOT VALID;
    END IF;
END $$;
CREATE INDEX IF NOT EXISTS idx_charges_reversal_of_id ON charges (reversal_of_id) WHERE reversal_of_id IS NOT NULL;

