-- Phase 25: the care team of an admission. Who is responsible for the patient and why: the attending doctor, the
-- admitting doctor (for a limited time), consulting specialists (through an accepted referral), covering doctors (for a
-- stated period) and emergency access (time-limited, with a reason). Membership grants clinical write access to the
-- admission; it ends explicitly, by expiry, or at discharge. Rows are never deleted: ending a membership fills the
-- ended_* columns, so the table is also the history.
CREATE TABLE admission_care_team (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    admission_id UUID NOT NULL REFERENCES admissions (id),
    patient_id UUID NOT NULL,
    staff_id UUID NOT NULL,
    staff_name VARCHAR(200),
    department_id UUID,
    department_name VARCHAR(200),
    role VARCHAR(20) NOT NULL,
    source_type VARCHAR(30) NOT NULL,
    source_id UUID,
    reason VARCHAR(500),
    started_at TIMESTAMPTZ NOT NULL,
    expires_at TIMESTAMPTZ,
    ended_at TIMESTAMPTZ,
    ended_by UUID,
    ended_by_name VARCHAR(200),
    end_reason VARCHAR(500),
    added_by UUID,
    added_by_name VARCHAR(200),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_care_team_role CHECK (role IN ('ATTENDING', 'ADMITTING', 'CONSULTANT', 'COVERING', 'EMERGENCY')),
    CONSTRAINT ck_care_team_source CHECK (source_type IN ('ADMISSION', 'ATTENDING_CHANGE', 'REFERRAL', 'COVERAGE',
        'EMERGENCY_ACCESS', 'BACKFILL')),
    CONSTRAINT ck_care_team_expiry CHECK (expires_at IS NULL OR expires_at > started_at),
    CONSTRAINT ck_care_team_end CHECK (ended_at IS NULL OR ended_at >= started_at)
);
-- One current attending doctor per admission.
CREATE UNIQUE INDEX uk_care_team_attending ON admission_care_team (admission_id)
    WHERE role = 'ATTENDING' AND ended_at IS NULL;
-- A referral adds its specialist once (repeated delivery is idempotent).
CREATE UNIQUE INDEX uk_care_team_source ON admission_care_team (admission_id, source_type, source_id)
    WHERE source_id IS NOT NULL;
CREATE INDEX idx_care_team_admission ON admission_care_team (tenant_id, hospital_id, admission_id, started_at);
CREATE INDEX idx_care_team_staff_open ON admission_care_team (tenant_id, hospital_id, staff_id) WHERE ended_at IS NULL;

-- Existing admissions: the current attending doctor (and the admitting doctor while the admission is open) become the
-- care team, so nothing that worked before loses access.
INSERT INTO admission_care_team (id, tenant_id, hospital_id, admission_id, patient_id, staff_id, staff_name, department_id,
                                 role, source_type, reason, started_at, ended_at, end_reason, created_at, updated_at)
SELECT gen_random_uuid(), a.tenant_id, a.hospital_id, a.id, a.patient_id, a.attending_doctor_id, a.attending_doctor_name,
       a.department_id, 'ATTENDING', 'BACKFILL', 'Attending doctor at the time care teams were introduced', a.admitted_at,
       CASE WHEN a.status IN ('ADMITTED', 'DISCHARGE_INITIATED') THEN NULL ELSE GREATEST(COALESCE(a.discharged_at, a.updated_at), a.admitted_at) END,
       CASE WHEN a.status IN ('ADMITTED', 'DISCHARGE_INITIATED') THEN NULL ELSE 'Admission closed' END,
       NOW(), NOW()
FROM admissions a
WHERE a.attending_doctor_id IS NOT NULL;

INSERT INTO admission_care_team (id, tenant_id, hospital_id, admission_id, patient_id, staff_id, staff_name, department_id,
                                 role, source_type, reason, started_at, ended_at, end_reason, created_at, updated_at)
SELECT gen_random_uuid(), a.tenant_id, a.hospital_id, a.id, a.patient_id, a.admitting_doctor_id, a.admitting_doctor_name,
       a.department_id, 'ADMITTING', 'BACKFILL', 'Admitting doctor at the time care teams were introduced', a.admitted_at,
       CASE WHEN a.status IN ('ADMITTED', 'DISCHARGE_INITIATED') THEN NULL ELSE GREATEST(COALESCE(a.discharged_at, a.updated_at), a.admitted_at) END,
       CASE WHEN a.status IN ('ADMITTED', 'DISCHARGE_INITIATED') THEN NULL ELSE 'Admission closed' END,
       NOW(), NOW()
FROM admissions a
WHERE a.admitting_doctor_id IS NOT NULL AND a.admitting_doctor_id IS DISTINCT FROM a.attending_doctor_id;

-- Rounds may now record the care-team role of the doctor.
ALTER TABLE doctor_rounds DROP CONSTRAINT IF EXISTS ck_doctor_rounds_relation;
ALTER TABLE doctor_rounds ADD CONSTRAINT ck_doctor_rounds_relation
    CHECK (doctor_relation IS NULL OR doctor_relation IN ('ATTENDING', 'ADMITTING', 'CONSULTANT', 'COVERING', 'EMERGENCY', 'OTHER'));
