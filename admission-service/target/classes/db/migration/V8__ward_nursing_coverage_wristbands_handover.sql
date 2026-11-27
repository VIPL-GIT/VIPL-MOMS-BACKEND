-- Phase 21: ward-based, shift-aware nursing.
-- Patients belong to an admission and its current ward; nurses belong to ward coverage for a period of time.
-- No table links a patient to a nurse: access is resolved from coverage -> ward -> the admission's current ward.

-- One period of nursing coverage (a shift, a temporary cover, a substitution, emergency or on-call duty).
CREATE TABLE nursing_coverage (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    staff_id UUID NOT NULL,
    staff_name VARCHAR(200) NOT NULL,
    coverage_role VARCHAR(30) NOT NULL,
    coverage_type VARCHAR(30) NOT NULL,
    hospital_wide BOOLEAN NOT NULL DEFAULT FALSE,
    shift_name VARCHAR(80) NOT NULL,
    starts_at TIMESTAMPTZ NOT NULL,
    ends_at TIMESTAMPTZ NOT NULL,
    substitutes_for_staff_id UUID,
    substitutes_for_name VARCHAR(200),
    supervisor_staff_id UUID,
    supervisor_name VARCHAR(200),
    notes VARCHAR(500),
    cancelled_at TIMESTAMPTZ,
    cancelled_by UUID,
    cancel_reason VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_nursing_coverage_role CHECK (coverage_role IN ('WARD_NURSE', 'SENIOR_NURSE', 'SUPERVISOR')),
    CONSTRAINT ck_nursing_coverage_type CHECK (coverage_type IN ('REGULAR', 'TEMPORARY', 'SUBSTITUTE', 'EMERGENCY', 'ON_CALL')),
    CONSTRAINT ck_nursing_coverage_period CHECK (ends_at > starts_at),
    -- Hospital-wide coverage is a supervisory scope; a ward nurse always covers named wards.
    CONSTRAINT ck_nursing_coverage_hospital_wide CHECK (NOT hospital_wide OR coverage_role IN ('SENIOR_NURSE', 'SUPERVISOR'))
);
CREATE INDEX idx_nursing_coverage_staff_period ON nursing_coverage (tenant_id, hospital_id, staff_id, starts_at, ends_at)
    WHERE cancelled_at IS NULL;
CREATE INDEX idx_nursing_coverage_hospital_period ON nursing_coverage (tenant_id, hospital_id, starts_at, ends_at)
    WHERE cancelled_at IS NULL;

CREATE TABLE nursing_coverage_wards (
    coverage_id UUID NOT NULL REFERENCES nursing_coverage(id) ON DELETE CASCADE,
    ward_id UUID NOT NULL REFERENCES wards(id),
    PRIMARY KEY (coverage_id, ward_id)
);
CREATE INDEX idx_nursing_coverage_wards_ward ON nursing_coverage_wards (ward_id);

-- Wristband: the scannable payload is a random server-issued token, never the UHID or clinical data.
CREATE TABLE admission_wristbands (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    admission_id UUID NOT NULL REFERENCES admissions(id),
    patient_id UUID NOT NULL,
    token VARCHAR(64) NOT NULL,
    status VARCHAR(20) NOT NULL,
    issued_at TIMESTAMPTZ NOT NULL,
    issued_by UUID,
    issued_by_name VARCHAR(200),
    print_count INT NOT NULL DEFAULT 0,
    last_printed_at TIMESTAMPTZ,
    ended_at TIMESTAMPTZ,
    ended_by UUID,
    end_reason VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uq_admission_wristbands_token UNIQUE (token),
    CONSTRAINT ck_admission_wristbands_status CHECK (status IN ('ACTIVE', 'REPLACED', 'REVOKED'))
);
-- At most one active band per admission.
CREATE UNIQUE INDEX uq_admission_wristbands_active ON admission_wristbands (admission_id) WHERE status = 'ACTIVE';

-- Ward handover from the outgoing shift; the incoming nurse acknowledges it. Task states are always read live.
CREATE TABLE nursing_handovers (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    ward_id UUID NOT NULL REFERENCES wards(id),
    shift_name VARCHAR(80),
    handed_over_by UUID NOT NULL,
    handed_over_by_name VARCHAR(200),
    handed_over_at TIMESTAMPTZ NOT NULL,
    summary VARCHAR(4000),
    patients_count INT NOT NULL DEFAULT 0,
    status VARCHAR(20) NOT NULL,
    acknowledged_by UUID,
    acknowledged_by_name VARCHAR(200),
    acknowledged_at TIMESTAMPTZ,
    acknowledgement_note VARCHAR(1000),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_nursing_handovers_status CHECK (status IN ('SUBMITTED', 'ACKNOWLEDGED'))
);
CREATE INDEX idx_nursing_handovers_ward ON nursing_handovers (tenant_id, hospital_id, ward_id, handed_over_at DESC);

CREATE TABLE nursing_handover_notes (
    id UUID PRIMARY KEY,
    handover_id UUID NOT NULL REFERENCES nursing_handovers(id) ON DELETE CASCADE,
    admission_id UUID NOT NULL REFERENCES admissions(id),
    note VARCHAR(2000) NOT NULL,
    CONSTRAINT uq_nursing_handover_notes UNIQUE (handover_id, admission_id)
);

-- Observations keep the name of the person who recorded them (authorship survives shift changes).
ALTER TABLE nursing_observations ADD COLUMN recorded_by_name VARCHAR(200);
