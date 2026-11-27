-- Phase 6 relationship integrity. NOT VALID: enforced for every new or changed row from now on, without failing
-- the migration on a database that already holds orphans. Find any with docs/RELATIONSHIP_INTEGRITY.md, repair,
-- then run ALTER TABLE ... VALIDATE CONSTRAINT ... (takes only a SHARE UPDATE EXCLUSIVE lock).

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'fk_patient_merged_into') THEN
        ALTER TABLE patients ADD CONSTRAINT fk_patient_merged_into FOREIGN KEY (merged_into_patient_id) REFERENCES patients(id) NOT VALID;
    END IF;
END $$;
CREATE INDEX IF NOT EXISTS idx_patients_merged_into_patient_id ON patients (merged_into_patient_id) WHERE merged_into_patient_id IS NOT NULL;


CREATE INDEX IF NOT EXISTS idx_patient_status_history_patient_id ON patient_status_history (patient_id);
CREATE INDEX IF NOT EXISTS idx_patient_merges_survivor_patient_id ON patient_merges (survivor_patient_id);
