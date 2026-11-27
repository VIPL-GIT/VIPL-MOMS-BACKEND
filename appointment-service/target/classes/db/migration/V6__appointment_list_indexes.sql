-- Phase 6 performance (measured on 7.6 lakh appointments, docs/PERFORMANCE.md). CONCURRENTLY: an upgrade does not
-- block booking while these build. Only CONCURRENTLY statements here (Flyway runs the file outside a transaction).
-- An interrupted earlier attempt leaves INVALID indexes that IF NOT EXISTS would keep: drop leftovers first.
DROP INDEX CONCURRENTLY IF EXISTS idx_appointments_day_order;
DROP INDEX CONCURRENTLY IF EXISTS idx_appointments_number_trgm;
DROP INDEX CONCURRENTLY IF EXISTS idx_appointments_patient_name_trgm;
DROP INDEX CONCURRENTLY IF EXISTS idx_appointments_patient_uhid_trgm;
DROP INDEX CONCURRENTLY IF EXISTS idx_appointments_patient_mrn_trgm;
DROP INDEX CONCURRENTLY IF EXISTS idx_appointments_doctor_name_trgm;
-- Day view in clinic order, and newest-first history (walked backwards).
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_appointments_day_order
    ON appointments (tenant_id, hospital_id, appointment_date, start_time, id);
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_appointments_number_trgm ON appointments USING gin (lower(appointment_number) gin_trgm_ops);
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_appointments_patient_name_trgm ON appointments USING gin (lower(patient_name) gin_trgm_ops);
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_appointments_patient_uhid_trgm ON appointments USING gin (lower(patient_uhid) gin_trgm_ops);
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_appointments_patient_mrn_trgm ON appointments USING gin (lower(patient_mrn) gin_trgm_ops);
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_appointments_doctor_name_trgm ON appointments USING gin (lower(doctor_name) gin_trgm_ops);
