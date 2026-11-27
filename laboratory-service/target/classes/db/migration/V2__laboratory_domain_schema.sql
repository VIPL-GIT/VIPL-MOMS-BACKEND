-- laboratory-service: domain schema (generated from the service domain spec; reviewed and versioned).

CREATE TABLE lab_test_definitions (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    code VARCHAR(40) NOT NULL,
    name VARCHAR(200) NOT NULL,
    service_id UUID NOT NULL,
    section VARCHAR(40) NOT NULL,
    specimen_type VARCHAR(40) NOT NULL,
    container VARCHAR(80),
    turnaround_hours INTEGER,
    method VARCHAR(200),
    status VARCHAR(40) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_lab_test_definitions_section CHECK (section IN ('HAEMATOLOGY', 'BIOCHEMISTRY', 'MICROBIOLOGY', 'CLINICAL_PATHOLOGY', 'HISTOPATHOLOGY', 'SEROLOGY', 'IMMUNOLOGY', 'MOLECULAR', 'OTHER')),
    CONSTRAINT ck_lab_test_definitions_specimen_type CHECK (specimen_type IN ('WHOLE_BLOOD', 'SERUM', 'PLASMA', 'URINE', 'STOOL', 'SPUTUM', 'CSF', 'SWAB', 'TISSUE', 'BODY_FLUID', 'OTHER')),
    CONSTRAINT ck_lab_test_definitions_turnaround_hours_min CHECK (turnaround_hours IS NULL OR turnaround_hours >= 1),
    CONSTRAINT ck_lab_test_definitions_status CHECK (status IN ('ACTIVE', 'INACTIVE'))
);
CREATE INDEX idx_lab_test_definitions_scope ON lab_test_definitions (tenant_id, hospital_id, status);
CREATE UNIQUE INDEX uk_lab_test_definitions_code ON lab_test_definitions (tenant_id, hospital_id, lower(code));

CREATE TABLE lab_test_parameters (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    test_definition_id UUID NOT NULL REFERENCES lab_test_definitions(id),
    code VARCHAR(40) NOT NULL,
    name VARCHAR(200) NOT NULL,
    unit VARCHAR(40),
    result_type VARCHAR(40) NOT NULL,
    reference_low NUMERIC(12,4),
    reference_high NUMERIC(12,4),
    critical_low NUMERIC(12,4),
    critical_high NUMERIC(12,4),
    reference_text VARCHAR(200),
    sort_order INTEGER NOT NULL DEFAULT 0,
    status VARCHAR(40) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_lab_test_parameters_result_type CHECK (result_type IN ('NUMERIC', 'TEXT')),
    CONSTRAINT ck_lab_test_parameters_sort_order_min CHECK (sort_order IS NULL OR sort_order >= 0),
    CONSTRAINT ck_lab_test_parameters_status CHECK (status IN ('ACTIVE', 'INACTIVE')),
    CONSTRAINT uk_lab_parameter_code UNIQUE (test_definition_id, code),
    CONSTRAINT ck_lab_parameter_range CHECK (reference_low IS NULL OR reference_high IS NULL OR reference_low <= reference_high)
);
CREATE INDEX idx_lab_test_parameters_scope ON lab_test_parameters (tenant_id, hospital_id, status);
CREATE INDEX idx_lab_test_parameters_test_definition_id ON lab_test_parameters (test_definition_id);

CREATE TABLE lab_orders (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    clinical_order_id UUID NOT NULL,
    clinical_order_number VARCHAR(30) NOT NULL,
    encounter_id UUID NOT NULL,
    patient_id UUID NOT NULL,
    patient_name VARCHAR(200) NOT NULL,
    patient_uhid VARCHAR(30),
    patient_gender VARCHAR(20),
    patient_date_of_birth DATE,
    service_id UUID NOT NULL,
    service_code VARCHAR(40),
    service_name VARCHAR(200) NOT NULL,
    test_definition_id UUID REFERENCES lab_test_definitions(id),
    priority VARCHAR(40) NOT NULL,
    status VARCHAR(40) NOT NULL DEFAULT 'ORDERED',
    clinical_notes VARCHAR(1000),
    ordering_doctor_id UUID,
    ordering_doctor_name VARCHAR(200),
    ordered_at TIMESTAMPTZ NOT NULL,
    specimen_number VARCHAR(30),
    collected_at TIMESTAMPTZ,
    collected_by UUID,
    received_at TIMESTAMPTZ,
    result_entered_at TIMESTAMPTZ,
    result_entered_by UUID,
    verified_at TIMESTAMPTZ,
    verified_by UUID,
    verifier_name VARCHAR(200),
    rejection_count INTEGER NOT NULL DEFAULT 0,
    last_rejection_reason VARCHAR(500),
    cancellation_reason VARCHAR(500),
    critical_result BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_lab_orders_priority CHECK (priority IN ('ROUTINE', 'URGENT', 'STAT')),
    CONSTRAINT ck_lab_orders_status CHECK (status IN ('ORDERED', 'SAMPLE_COLLECTED', 'RECEIVED', 'RESULT_ENTERED', 'VERIFIED', 'CANCELLED')),
    CONSTRAINT uk_lab_orders_clinical_order UNIQUE (clinical_order_id)
);
CREATE INDEX idx_lab_orders_scope ON lab_orders (tenant_id, hospital_id, status);
CREATE INDEX idx_lab_orders_test_definition_id ON lab_orders (test_definition_id);
CREATE INDEX idx_lab_orders_worklist ON lab_orders (tenant_id, hospital_id, status, priority, ordered_at);
CREATE INDEX idx_lab_orders_patient ON lab_orders (tenant_id, hospital_id, patient_id);

CREATE TABLE lab_results (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    lab_order_id UUID NOT NULL REFERENCES lab_orders(id),
    parameter_id UUID NOT NULL REFERENCES lab_test_parameters(id),
    parameter_name VARCHAR(200) NOT NULL,
    unit VARCHAR(40),
    numeric_value NUMERIC(14,4),
    text_value VARCHAR(1000),
    reference_range VARCHAR(200),
    flag VARCHAR(40) NOT NULL,
    comment VARCHAR(500),
    sort_order INTEGER NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_lab_results_flag CHECK (flag IN ('NORMAL', 'LOW', 'HIGH', 'CRITICAL_LOW', 'CRITICAL_HIGH', 'ABNORMAL')),
    CONSTRAINT uk_lab_results_parameter UNIQUE (lab_order_id, parameter_id),
    CONSTRAINT ck_lab_results_value CHECK (numeric_value IS NOT NULL OR text_value IS NOT NULL)
);
CREATE INDEX idx_lab_results_scope ON lab_results (tenant_id, hospital_id);
CREATE INDEX idx_lab_results_lab_order_id ON lab_results (lab_order_id);
CREATE INDEX idx_lab_results_parameter_id ON lab_results (parameter_id);
