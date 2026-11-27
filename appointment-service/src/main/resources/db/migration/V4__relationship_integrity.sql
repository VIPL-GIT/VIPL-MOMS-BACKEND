-- Phase 6 relationship integrity. NOT VALID: enforced for every new or changed row from now on, without failing
-- the migration on a database that already holds orphans. Find any with docs/RELATIONSHIP_INTEGRITY.md, repair,
-- then run ALTER TABLE ... VALIDATE CONSTRAINT ... (takes only a SHARE UPDATE EXCLUSIVE lock).

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'fk_appointment_rescheduled_from') THEN
        ALTER TABLE appointments ADD CONSTRAINT fk_appointment_rescheduled_from FOREIGN KEY (rescheduled_from_id) REFERENCES appointments(id) NOT VALID;
    END IF;
END $$;
CREATE INDEX IF NOT EXISTS idx_appointments_rescheduled_from_id ON appointments (rescheduled_from_id) WHERE rescheduled_from_id IS NOT NULL;

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'fk_appointment_rescheduled_to') THEN
        ALTER TABLE appointments ADD CONSTRAINT fk_appointment_rescheduled_to FOREIGN KEY (rescheduled_to_id) REFERENCES appointments(id) NOT VALID;
    END IF;
END $$;
CREATE INDEX IF NOT EXISTS idx_appointments_rescheduled_to_id ON appointments (rescheduled_to_id) WHERE rescheduled_to_id IS NOT NULL;

