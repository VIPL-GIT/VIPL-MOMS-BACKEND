-- Phase 6 performance (measured: see docs/PERFORMANCE.md). CONCURRENTLY so a production upgrade does not block
-- patient registration while the indexes build; Flyway runs this file outside a transaction for that reason.
-- Must contain only CONCURRENTLY statements (Flyway runs it outside a transaction and refuses mixed files).
-- If the database role has a statement_timeout, lift it for the upgrade: a long index build would be cancelled.
-- If an earlier attempt was interrupted, CONCURRENTLY leaves an INVALID index that IF NOT EXISTS would keep:
-- drop any leftovers first (they are new in this migration, so nothing else depends on them).
DROP INDEX CONCURRENTLY IF EXISTS idx_patient_registrations_recent;
DROP INDEX CONCURRENTLY IF EXISTS idx_patient_registrations_mrn_trgm;
DROP INDEX CONCURRENTLY IF EXISTS idx_patients_first_name_trgm;
DROP INDEX CONCURRENTLY IF EXISTS idx_patients_last_name_trgm;
DROP INDEX CONCURRENTLY IF EXISTS idx_patients_mobile_trgm;
DROP INDEX CONCURRENTLY IF EXISTS idx_patients_uhid_trgm;
DROP INDEX CONCURRENTLY IF EXISTS idx_patients_abha_trgm;
-- Newest-first patient list and deep pages: an index walk instead of sorting every registration of the hospital.
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_patient_registrations_recent
    ON patient_registrations (tenant_id, hospital_id, registered_at DESC, id);
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_patient_registrations_mrn_trgm
    ON patient_registrations USING gin (lower(mrn) gin_trgm_ops);
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_patients_first_name_trgm ON patients USING gin (lower(first_name) gin_trgm_ops);
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_patients_last_name_trgm ON patients USING gin (lower(last_name) gin_trgm_ops);
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_patients_mobile_trgm ON patients USING gin (mobile gin_trgm_ops);
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_patients_uhid_trgm ON patients USING gin (lower(uhid) gin_trgm_ops);
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_patients_abha_trgm ON patients USING gin (abha_number gin_trgm_ops);
