-- Phase 6 performance (pattern measured on patients and appointments, docs/PERFORMANCE.md).
-- CONCURRENTLY: an upgrade does not block writes while these build. Only CONCURRENTLY statements in this file
-- (Flyway runs it outside a transaction). Leftovers of an interrupted attempt are INVALID: drop them first.
DROP INDEX CONCURRENTLY IF EXISTS idx_clinical_documents_recent;
DROP INDEX CONCURRENTLY IF EXISTS idx_clinical_documents_title_trgm;
-- Newest/oldest-first list of the hospital without sorting the whole table.
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_clinical_documents_recent ON clinical_documents (tenant_id, hospital_id, document_date, id);
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_clinical_documents_title_trgm ON clinical_documents USING gin (lower(title) gin_trgm_ops);
