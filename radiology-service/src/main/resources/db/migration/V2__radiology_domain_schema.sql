-- radiology-service: domain schema (generated from the service domain spec; reviewed and versioned).

CREATE TABLE imaging_examinations (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    code VARCHAR(40) NOT NULL,
    name VARCHAR(200) NOT NULL,
    service_id UUID NOT NULL,
    modality VARCHAR(40) NOT NULL,
    body_part VARCHAR(100),
    contrast_required BOOLEAN NOT NULL DEFAULT FALSE,
    preparation_instructions VARCHAR(1000),
    duration_minutes INTEGER,
    status VARCHAR(40) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_imaging_examinations_modality CHECK (modality IN ('XRAY', 'CT', 'MRI', 'ULTRASOUND', 'MAMMOGRAPHY', 'FLUOROSCOPY', 'DEXA', 'PET_CT', 'OTHER')),
    CONSTRAINT ck_imaging_examinations_duration_minutes_min CHECK (duration_minutes IS NULL OR duration_minutes >= 5),
    CONSTRAINT ck_imaging_examinations_status CHECK (status IN ('ACTIVE', 'INACTIVE'))
);
CREATE INDEX idx_imaging_examinations_scope ON imaging_examinations (tenant_id, hospital_id, status);
CREATE UNIQUE INDEX uk_imaging_examinations_code ON imaging_examinations (tenant_id, hospital_id, lower(code));

CREATE TABLE imaging_orders (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    clinical_order_id UUID NOT NULL,
    clinical_order_number VARCHAR(30) NOT NULL,
    encounter_id UUID NOT NULL,
    patient_id UUID NOT NULL,
    patient_name VARCHAR(200) NOT NULL,
    patient_uhid VARCHAR(30),
    service_id UUID NOT NULL,
    service_name VARCHAR(200) NOT NULL,
    examination_id UUID REFERENCES imaging_examinations(id),
    priority VARCHAR(40) NOT NULL,
    status VARCHAR(40) NOT NULL DEFAULT 'ORDERED',
    clinical_notes VARCHAR(1000),
    ordering_doctor_name VARCHAR(200),
    ordered_at TIMESTAMPTZ NOT NULL,
    scheduled_at TIMESTAMPTZ,
    room_name VARCHAR(100),
    performed_at TIMESTAMPTZ,
    performed_by UUID,
    accession_number VARCHAR(30),
    study_instance_uid VARCHAR(128),
    pacs_url VARCHAR(500),
    findings TEXT,
    impression VARCHAR(4000),
    reported_at TIMESTAMPTZ,
    reported_by UUID,
    verified_at TIMESTAMPTZ,
    verified_by UUID,
    verifier_name VARCHAR(200),
    cancellation_reason VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_imaging_orders_priority CHECK (priority IN ('ROUTINE', 'URGENT', 'STAT')),
    CONSTRAINT ck_imaging_orders_status CHECK (status IN ('ORDERED', 'SCHEDULED', 'PERFORMED', 'REPORTED', 'VERIFIED', 'CANCELLED')),
    CONSTRAINT uk_imaging_orders_clinical_order UNIQUE (clinical_order_id)
);
CREATE INDEX idx_imaging_orders_scope ON imaging_orders (tenant_id, hospital_id, status);
CREATE INDEX idx_imaging_orders_examination_id ON imaging_orders (examination_id);
CREATE INDEX idx_imaging_worklist ON imaging_orders (tenant_id, hospital_id, status, priority, ordered_at);
