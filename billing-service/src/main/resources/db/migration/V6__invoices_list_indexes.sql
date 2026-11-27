-- Phase 6 performance (pattern measured on patients and appointments, docs/PERFORMANCE.md).
-- CONCURRENTLY: an upgrade does not block writes while these build. Only CONCURRENTLY statements in this file
-- (Flyway runs it outside a transaction). Leftovers of an interrupted attempt are INVALID: drop them first.
DROP INDEX CONCURRENTLY IF EXISTS idx_invoices_recent;
DROP INDEX CONCURRENTLY IF EXISTS idx_invoices_invoice_number_trgm;
DROP INDEX CONCURRENTLY IF EXISTS idx_invoices_patient_name_trgm;
DROP INDEX CONCURRENTLY IF EXISTS idx_invoices_patient_uhid_trgm;
-- Newest/oldest-first list of the hospital without sorting the whole table.
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_invoices_recent ON invoices (tenant_id, hospital_id, created_at, id);
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_invoices_invoice_number_trgm ON invoices USING gin (lower(invoice_number) gin_trgm_ops);
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_invoices_patient_name_trgm ON invoices USING gin (lower(patient_name) gin_trgm_ops);
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_invoices_patient_uhid_trgm ON invoices USING gin (lower(patient_uhid) gin_trgm_ops);
