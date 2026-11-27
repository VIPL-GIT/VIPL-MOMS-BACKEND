-- Phase 13.
-- 1. Referrals can be answered: accepted or declined by the receiving clinician and completed when the patient is
--    seen (linked to that encounter). Names are copied at creation so inboxes need no extra lookups.
ALTER TABLE referrals
    ADD COLUMN IF NOT EXISTS referring_doctor_id UUID,
    ADD COLUMN IF NOT EXISTS referring_doctor_name VARCHAR(200),
    ADD COLUMN IF NOT EXISTS patient_name VARCHAR(250),
    ADD COLUMN IF NOT EXISTS patient_uhid VARCHAR(60),
    ADD COLUMN IF NOT EXISTS to_department_name VARCHAR(200),
    ADD COLUMN IF NOT EXISTS to_doctor_name VARCHAR(200),
    ADD COLUMN IF NOT EXISTS responded_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS responded_by UUID,
    ADD COLUMN IF NOT EXISTS response_note VARCHAR(1000),
    ADD COLUMN IF NOT EXISTS completed_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS seen_encounter_id UUID REFERENCES encounters(id);

UPDATE referrals r
SET referring_doctor_id = e.doctor_id, referring_doctor_name = e.doctor_name,
    patient_name = e.patient_name, patient_uhid = e.patient_uhid
FROM encounters e
WHERE e.id = r.encounter_id AND r.referring_doctor_id IS NULL;

CREATE INDEX IF NOT EXISTS idx_referrals_inbox_doctor ON referrals (tenant_id, hospital_id, to_doctor_id, status, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_referrals_inbox_department ON referrals (tenant_id, hospital_id, to_department_id, status, created_at DESC);

-- 2. A doctor can stop one medicine without cancelling the whole prescription.
ALTER TABLE prescription_items
    ADD COLUMN IF NOT EXISTS discontinued_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS discontinued_by UUID,
    ADD COLUMN IF NOT EXISTS discontinue_reason VARCHAR(500);

-- 3. Medication administration record (inpatient medication chart). Every entry belongs to one prescribed item;
--    mistakes are marked entered-in-error, never deleted.
CREATE TABLE IF NOT EXISTS medication_administrations (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    prescription_item_id UUID NOT NULL REFERENCES prescription_items(id),
    prescription_id UUID NOT NULL REFERENCES prescriptions(id),
    encounter_id UUID NOT NULL REFERENCES encounters(id),
    admission_id UUID,
    patient_id UUID NOT NULL,
    outcome VARCHAR(20) NOT NULL,
    administered_at TIMESTAMPTZ NOT NULL,
    dose_given VARCHAR(120),
    route VARCHAR(40),
    reason VARCHAR(500),
    notes VARCHAR(1000),
    administered_by UUID NOT NULL,
    administered_by_name VARCHAR(200),
    entered_in_error_at TIMESTAMPTZ,
    entered_in_error_by UUID,
    entered_in_error_reason VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_medication_administrations_outcome CHECK (outcome IN ('GIVEN', 'HELD', 'REFUSED', 'MISSED')),
    CONSTRAINT ck_medication_administrations_reason CHECK (outcome = 'GIVEN' OR reason IS NOT NULL)
);
CREATE INDEX IF NOT EXISTS idx_med_admin_item ON medication_administrations (prescription_item_id, administered_at DESC);
CREATE INDEX IF NOT EXISTS idx_med_admin_admission ON medication_administrations (tenant_id, hospital_id, admission_id, administered_at DESC);
CREATE INDEX IF NOT EXISTS idx_med_admin_patient ON medication_administrations (tenant_id, hospital_id, patient_id, administered_at DESC);
