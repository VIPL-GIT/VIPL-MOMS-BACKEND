-- Phase 22d: complete ward-round records. Any doctor of the hospital may see an inpatient; each round keeps which
-- doctor saw the patient, in what capacity, when, what they found and instructed, and who wrote the entry. A round
-- written down by a nurse for the doctor stays "awaiting confirmation" until that doctor confirms it. Rounds are
-- never edited: corrections are added as addenda.
ALTER TABLE doctor_rounds ADD COLUMN round_type VARCHAR(30) NOT NULL DEFAULT 'ROUTINE';
ALTER TABLE doctor_rounds ADD CONSTRAINT ck_doctor_rounds_type
    CHECK (round_type IN ('ROUTINE', 'CONSULTANT_REVIEW', 'CROSS_CONSULTATION', 'ON_CALL', 'EMERGENCY'));
-- The doctor's relation to the admission when the round was recorded (rounds before Phase 22d: not recorded).
ALTER TABLE doctor_rounds ADD COLUMN doctor_relation VARCHAR(20);
ALTER TABLE doctor_rounds ADD CONSTRAINT ck_doctor_rounds_relation
    CHECK (doctor_relation IS NULL OR doctor_relation IN ('ATTENDING', 'ADMITTING', 'OTHER'));
ALTER TABLE doctor_rounds ADD COLUMN patient_condition VARCHAR(20);
ALTER TABLE doctor_rounds ADD CONSTRAINT ck_doctor_rounds_condition
    CHECK (patient_condition IS NULL OR patient_condition IN ('STABLE', 'IMPROVING', 'UNCHANGED', 'DETERIORATING', 'CRITICAL'));
ALTER TABLE doctor_rounds ADD COLUMN complaints VARCHAR(2000);
ALTER TABLE doctor_rounds ADD COLUMN assessment VARCHAR(2000);
ALTER TABLE doctor_rounds ADD COLUMN nursing_instructions VARCHAR(2000);
ALTER TABLE doctor_rounds ADD COLUMN next_review_at TIMESTAMPTZ;
-- Who wrote the entry (the doctor, or a nurse writing it down for the doctor) and the doctor's confirmation.
ALTER TABLE doctor_rounds ADD COLUMN recorded_by UUID;
ALTER TABLE doctor_rounds ADD COLUMN recorded_by_name VARCHAR(200);
ALTER TABLE doctor_rounds ADD COLUMN recorded_on_behalf BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE doctor_rounds ADD COLUMN confirmed_at TIMESTAMPTZ;
UPDATE doctor_rounds SET recorded_by = doctor_id, recorded_by_name = doctor_name, confirmed_at = created_at
WHERE recorded_by IS NULL;
CREATE INDEX idx_doctor_rounds_doctor ON doctor_rounds (tenant_id, hospital_id, doctor_id, round_at);
CREATE INDEX idx_doctor_rounds_unconfirmed ON doctor_rounds (doctor_id) WHERE recorded_on_behalf AND confirmed_at IS NULL;

CREATE TABLE doctor_round_addenda (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    round_id UUID NOT NULL REFERENCES doctor_rounds (id),
    note VARCHAR(2000) NOT NULL,
    added_by UUID,
    added_by_name VARCHAR(200),
    added_at TIMESTAMPTZ NOT NULL
);
CREATE INDEX idx_doctor_round_addenda_round ON doctor_round_addenda (round_id, added_at);
