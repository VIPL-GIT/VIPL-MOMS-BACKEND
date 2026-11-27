-- Phase 6 performance (pattern measured on patients and appointments, docs/PERFORMANCE.md).
-- CONCURRENTLY: an upgrade does not block writes while these build. Only CONCURRENTLY statements in this file
-- (Flyway runs it outside a transaction). Leftovers of an interrupted attempt are INVALID: drop them first.
DROP INDEX CONCURRENTLY IF EXISTS idx_lab_orders_recent;
DROP INDEX CONCURRENTLY IF EXISTS idx_lab_orders_clinical_order_number_trgm;
DROP INDEX CONCURRENTLY IF EXISTS idx_lab_orders_specimen_number_trgm;
DROP INDEX CONCURRENTLY IF EXISTS idx_lab_orders_patient_name_trgm;
DROP INDEX CONCURRENTLY IF EXISTS idx_lab_orders_patient_uhid_trgm;
DROP INDEX CONCURRENTLY IF EXISTS idx_lab_orders_service_name_trgm;
-- Newest/oldest-first list of the hospital without sorting the whole table.
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_lab_orders_recent ON lab_orders (tenant_id, hospital_id, ordered_at, id);
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_lab_orders_clinical_order_number_trgm ON lab_orders USING gin (lower(clinical_order_number) gin_trgm_ops);
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_lab_orders_specimen_number_trgm ON lab_orders USING gin (lower(specimen_number) gin_trgm_ops);
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_lab_orders_patient_name_trgm ON lab_orders USING gin (lower(patient_name) gin_trgm_ops);
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_lab_orders_patient_uhid_trgm ON lab_orders USING gin (lower(patient_uhid) gin_trgm_ops);
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_lab_orders_service_name_trgm ON lab_orders USING gin (lower(service_name) gin_trgm_ops);
