-- Phase 6 relationship integrity. NOT VALID: enforced for every new or changed row from now on, without failing
-- the migration on a database that already holds orphans. Find any with docs/RELATIONSHIP_INTEGRITY.md, repair,
-- then run ALTER TABLE ... VALIDATE CONSTRAINT ... (takes only a SHARE UPDATE EXCLUSIVE lock).

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'fk_emergency_visit_admission') THEN
        ALTER TABLE emergency_visits ADD CONSTRAINT fk_emergency_visit_admission FOREIGN KEY (admission_id) REFERENCES admissions(id) NOT VALID;
    END IF;
END $$;
CREATE INDEX IF NOT EXISTS idx_emergency_visits_admission_id ON emergency_visits (admission_id) WHERE admission_id IS NOT NULL;

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'fk_admission_emergency_visit') THEN
        ALTER TABLE admissions ADD CONSTRAINT fk_admission_emergency_visit FOREIGN KEY (emergency_visit_id) REFERENCES emergency_visits(id) NOT VALID;
    END IF;
END $$;
CREATE INDEX IF NOT EXISTS idx_admissions_emergency_visit_id ON admissions (emergency_visit_id) WHERE emergency_visit_id IS NOT NULL;

