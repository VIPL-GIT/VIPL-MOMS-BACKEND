-- Phase 7: the index for V9's search column (hospital first, then trigrams of the search text). CONCURRENTLY, so
-- this file runs outside a transaction and must contain only CONCURRENTLY statements. If an earlier attempt was
-- interrupted, CONCURRENTLY leaves an INVALID index that IF NOT EXISTS would keep, so drop leftovers first.
DROP INDEX CONCURRENTLY IF EXISTS idx_patient_registrations_hospital_search;
CREATE INDEX CONCURRENTLY IF NOT EXISTS idx_patient_registrations_hospital_search
    ON patient_registrations USING gin (hospital_id, search_text gin_trgm_ops);
