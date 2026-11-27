-- A charge can be on at most one active invoice line: prevents billing the same service twice.
CREATE UNIQUE INDEX uk_invoice_lines_active_charge ON invoice_lines (charge_id) WHERE active = TRUE;

-- The financial ledger is append-only: no updates or deletes, even by the application.
CREATE OR REPLACE FUNCTION ledger_entries_append_only() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'ledger_entries is append-only';
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_ledger_entries_no_update BEFORE UPDATE OR DELETE ON ledger_entries
    FOR EACH ROW EXECUTE FUNCTION ledger_entries_append_only();

ALTER TABLE ledger_entries ADD CONSTRAINT ck_ledger_one_side CHECK ((debit = 0) <> (credit = 0));
