-- Phase 6 relationship integrity. NOT VALID: enforced for every new or changed row from now on, without failing
-- the migration on a database that already holds orphans. Find any with docs/RELATIONSHIP_INTEGRITY.md, repair,
-- then run ALTER TABLE ... VALIDATE CONSTRAINT ... (takes only a SHARE UPDATE EXCLUSIVE lock).

DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint WHERE conname = 'fk_surgery_booking_encounter') THEN
        ALTER TABLE surgery_bookings ADD CONSTRAINT fk_surgery_booking_encounter FOREIGN KEY (encounter_id) REFERENCES encounters(id) NOT VALID;
    END IF;
END $$;
CREATE INDEX IF NOT EXISTS idx_surgery_bookings_encounter_id ON surgery_bookings (encounter_id) WHERE encounter_id IS NOT NULL;

