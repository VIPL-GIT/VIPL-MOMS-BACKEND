-- Phase 17: technician notes, who performed / reported (names for the report), and report amendments.
ALTER TABLE imaging_orders ADD COLUMN IF NOT EXISTS technician_notes TEXT;
ALTER TABLE imaging_orders ADD COLUMN IF NOT EXISTS performer_name VARCHAR(200);
ALTER TABLE imaging_orders ADD COLUMN IF NOT EXISTS reporter_name VARCHAR(200);
ALTER TABLE imaging_orders ADD COLUMN IF NOT EXISTS amended_at TIMESTAMPTZ;

-- A released report is never overwritten silently: every correction keeps the previous text, the reason and who made it.
CREATE TABLE IF NOT EXISTS imaging_report_amendments (
    id                  UUID PRIMARY KEY,
    tenant_id           UUID NOT NULL,
    hospital_id         UUID NOT NULL,
    imaging_order_id    UUID NOT NULL REFERENCES imaging_orders (id),
    previous_findings   TEXT,
    previous_impression VARCHAR(4000),
    findings            TEXT NOT NULL,
    impression          VARCHAR(4000) NOT NULL,
    reason              VARCHAR(1000) NOT NULL,
    amended_by          UUID,
    amended_by_name     VARCHAR(200),
    amended_at          TIMESTAMPTZ NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_imaging_amendments_order ON imaging_report_amendments (imaging_order_id, amended_at);
