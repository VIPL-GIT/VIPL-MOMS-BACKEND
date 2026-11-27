-- Phase 10: clinical history. Indexes for the patient timeline (patient + time) and the clinician activity view
-- (actor + time) of every event source, and the department name captured when an encounter is opened, so a
-- consultation keeps its original department even after the doctor moves to another department.
ALTER TABLE encounters ADD COLUMN IF NOT EXISTS department_name VARCHAR(200);

CREATE INDEX IF NOT EXISTS idx_encounters_doctor_started ON encounters (tenant_id, hospital_id, doctor_id, started_at);
CREATE INDEX IF NOT EXISTS idx_diagnoses_patient_created ON diagnoses (tenant_id, hospital_id, patient_id, created_at);
CREATE INDEX IF NOT EXISTS idx_vital_signs_patient_recorded ON vital_signs (tenant_id, hospital_id, patient_id, recorded_at);
CREATE INDEX IF NOT EXISTS idx_vital_signs_recorder ON vital_signs (tenant_id, hospital_id, recorded_by, recorded_at);
CREATE INDEX IF NOT EXISTS idx_treatment_plans_patient ON treatment_plans (tenant_id, hospital_id, patient_id, created_at);
CREATE INDEX IF NOT EXISTS idx_prescriptions_patient_issued ON prescriptions (tenant_id, hospital_id, patient_id, issued_at);
CREATE INDEX IF NOT EXISTS idx_prescriptions_prescriber_issued ON prescriptions (tenant_id, hospital_id, prescriber_id, issued_at);
CREATE INDEX IF NOT EXISTS idx_clinical_orders_patient_ordered ON clinical_orders (tenant_id, hospital_id, patient_id, ordered_at);
CREATE INDEX IF NOT EXISTS idx_clinical_orders_orderer ON clinical_orders (tenant_id, hospital_id, ordered_by, ordered_at);
CREATE INDEX IF NOT EXISTS idx_referrals_patient ON referrals (tenant_id, hospital_id, patient_id, created_at);
CREATE INDEX IF NOT EXISTS idx_surgery_bookings_patient ON surgery_bookings (tenant_id, hospital_id, patient_id);
CREATE INDEX IF NOT EXISTS idx_surgery_bookings_surgeon ON surgery_bookings (tenant_id, hospital_id, surgeon_id);
CREATE INDEX IF NOT EXISTS idx_surgery_bookings_anaesthetist ON surgery_bookings (tenant_id, hospital_id, anaesthetist_id)
    WHERE anaesthetist_id IS NOT NULL;

-- Diagnosis amendments on a completed (finalized) encounter: the original row is kept as SUPERSEDED and the
-- correction is a new row pointing at it, with the reason and the amending clinician.
ALTER TABLE diagnoses DROP CONSTRAINT IF EXISTS ck_diagnoses_status;
ALTER TABLE diagnoses ADD CONSTRAINT ck_diagnoses_status CHECK (status IN ('ACTIVE', 'RESOLVED', 'ENTERED_IN_ERROR', 'SUPERSEDED'));
ALTER TABLE diagnoses ADD COLUMN IF NOT EXISTS supersedes_id UUID REFERENCES diagnoses(id);
ALTER TABLE diagnoses ADD COLUMN IF NOT EXISTS amendment_reason VARCHAR(500);
ALTER TABLE diagnoses ADD COLUMN IF NOT EXISTS amended_by UUID;
CREATE UNIQUE INDEX IF NOT EXISTS uk_diagnoses_supersedes ON diagnoses (supersedes_id) WHERE supersedes_id IS NOT NULL;
