-- Operation theatre: no two live bookings of the same theatre may overlap in time.
-- btree_gist is a trusted extension (PostgreSQL 13+), creatable by the database owner.
CREATE EXTENSION IF NOT EXISTS btree_gist;
ALTER TABLE surgery_bookings ADD CONSTRAINT ex_surgery_theatre_overlap
    EXCLUDE USING gist (
        tenant_id WITH =,
        hospital_id WITH =,
        theatre_name WITH =,
        tstzrange(scheduled_start, scheduled_end) WITH &&)
    WHERE (status IN ('SCHEDULED', 'PRE_OP_CLEARED', 'IN_PROGRESS'));

-- One live encounter per appointment.
CREATE UNIQUE INDEX uk_encounters_appointment ON encounters (appointment_id)
    WHERE appointment_id IS NOT NULL AND status <> 'CANCELLED';

-- At most one active primary diagnosis per encounter.
CREATE UNIQUE INDEX uk_diagnoses_primary ON diagnoses (encounter_id)
    WHERE primary_diagnosis = TRUE AND status = 'ACTIVE';

-- Pre-operative safety: a surgery cannot be in progress/completed without consent and checklist.
ALTER TABLE surgery_bookings ADD CONSTRAINT ck_surgery_safety
    CHECK (status NOT IN ('IN_PROGRESS', 'COMPLETED') OR (consent_verified AND pre_op_checklist_complete));
