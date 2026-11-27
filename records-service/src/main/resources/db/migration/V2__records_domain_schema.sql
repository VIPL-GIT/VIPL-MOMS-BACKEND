-- records-service: domain schema (generated from the service domain spec; reviewed and versioned).

CREATE TABLE patient_allergies (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    patient_id UUID NOT NULL,
    allergen VARCHAR(200) NOT NULL,
    category VARCHAR(40) NOT NULL,
    medicine_id UUID,
    reaction VARCHAR(500),
    severity VARCHAR(40) NOT NULL,
    verification VARCHAR(40) NOT NULL DEFAULT 'UNCONFIRMED',
    onset_date DATE,
    notes VARCHAR(1000),
    recorded_hospital_id UUID,
    status VARCHAR(40) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_patient_allergies_category CHECK (category IN ('MEDICATION', 'FOOD', 'ENVIRONMENTAL', 'BIOLOGIC', 'OTHER')),
    CONSTRAINT ck_patient_allergies_severity CHECK (severity IN ('MILD', 'MODERATE', 'SEVERE', 'LIFE_THREATENING', 'UNKNOWN')),
    CONSTRAINT ck_patient_allergies_verification CHECK (verification IN ('UNCONFIRMED', 'CONFIRMED', 'REFUTED')),
    CONSTRAINT ck_patient_allergies_status CHECK (status IN ('ACTIVE', 'INACTIVE', 'RESOLVED', 'ENTERED_IN_ERROR'))
);
CREATE INDEX idx_patient_allergies_scope ON patient_allergies (tenant_id, status);

CREATE TABLE problem_list_entries (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    patient_id UUID NOT NULL,
    icd10_code VARCHAR(10),
    description VARCHAR(500) NOT NULL,
    onset_date DATE,
    resolved_date DATE,
    notes VARCHAR(1000),
    status VARCHAR(40) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_problem_list_entries_status CHECK (status IN ('ACTIVE', 'INACTIVE', 'RESOLVED', 'ENTERED_IN_ERROR')),
    CONSTRAINT ck_problem_dates CHECK (resolved_date IS NULL OR onset_date IS NULL OR resolved_date >= onset_date)
);
CREATE INDEX idx_problem_list_entries_scope ON problem_list_entries (tenant_id, status);

CREATE TABLE clinical_alerts (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    patient_id UUID NOT NULL,
    alert_type VARCHAR(40) NOT NULL,
    message VARCHAR(500) NOT NULL,
    severity VARCHAR(40) NOT NULL,
    valid_until DATE,
    status VARCHAR(40) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_clinical_alerts_alert_type CHECK (alert_type IN ('ALLERGY', 'INFECTION_CONTROL', 'FALL_RISK', 'DNR', 'PREGNANCY', 'BLEEDING_RISK', 'VIP', 'OTHER')),
    CONSTRAINT ck_clinical_alerts_severity CHECK (severity IN ('MILD', 'MODERATE', 'SEVERE', 'LIFE_THREATENING', 'UNKNOWN')),
    CONSTRAINT ck_clinical_alerts_status CHECK (status IN ('ACTIVE', 'INACTIVE', 'RESOLVED', 'ENTERED_IN_ERROR'))
);
CREATE INDEX idx_clinical_alerts_scope ON clinical_alerts (tenant_id, status);

CREATE TABLE clinical_documents (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    patient_id UUID NOT NULL,
    encounter_id UUID,
    document_type VARCHAR(40) NOT NULL,
    source VARCHAR(40) NOT NULL,
    title VARCHAR(250) NOT NULL,
    document_date DATE NOT NULL,
    external_facility VARCHAR(250),
    storage_key VARCHAR(500) NOT NULL,
    content_type VARCHAR(100) NOT NULL,
    size_bytes BIGINT NOT NULL,
    sha256 VARCHAR(64) NOT NULL,
    version_number INTEGER NOT NULL DEFAULT 1,
    supersedes_id UUID,
    confidential BOOLEAN NOT NULL DEFAULT FALSE,
    status VARCHAR(40) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_clinical_documents_document_type CHECK (document_type IN ('DISCHARGE_SUMMARY', 'LAB_REPORT', 'IMAGING_REPORT', 'PRESCRIPTION', 'REFERRAL_LETTER', 'CONSENT_FORM', 'EXTERNAL_RECORD', 'OPERATIVE_NOTE', 'OTHER')),
    CONSTRAINT ck_clinical_documents_source CHECK (source IN ('INTERNAL', 'EXTERNAL', 'PATIENT_UPLOADED')),
    CONSTRAINT ck_clinical_documents_size_bytes_min CHECK (size_bytes IS NULL OR size_bytes >= 1),
    CONSTRAINT ck_clinical_documents_status CHECK (status IN ('ACTIVE', 'INACTIVE', 'RESOLVED', 'ENTERED_IN_ERROR'))
);
CREATE INDEX idx_clinical_documents_scope ON clinical_documents (tenant_id, hospital_id, status);
