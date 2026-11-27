-- admission-service: domain schema (generated from the service domain spec; reviewed and versioned).

CREATE TABLE wards (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    code VARCHAR(30) NOT NULL,
    name VARCHAR(150) NOT NULL,
    ward_type VARCHAR(40) NOT NULL,
    department_id UUID,
    tariff_class VARCHAR(30) NOT NULL,
    bed_charge_service_id UUID,
    nursing_station VARCHAR(100),
    status VARCHAR(40) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_wards_ward_type CHECK (ward_type IN ('GENERAL', 'SEMI_PRIVATE', 'PRIVATE', 'ICU', 'NICU', 'PICU', 'HDU', 'EMERGENCY', 'MATERNITY', 'ISOLATION', 'DAYCARE')),
    CONSTRAINT ck_wards_status CHECK (status IN ('ACTIVE', 'INACTIVE'))
);
CREATE INDEX idx_wards_scope ON wards (tenant_id, hospital_id, status);
CREATE UNIQUE INDEX uk_wards_code ON wards (tenant_id, hospital_id, lower(code));

CREATE TABLE ward_beds (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    ward_id UUID NOT NULL REFERENCES wards(id),
    bed_id UUID NOT NULL,
    bed_number VARCHAR(50) NOT NULL,
    room_number VARCHAR(50),
    housekeeping_status VARCHAR(40) NOT NULL DEFAULT 'READY',
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_ward_beds_housekeeping_status CHECK (housekeeping_status IN ('READY', 'CLEANING', 'MAINTENANCE', 'BLOCKED')),
    CONSTRAINT uk_ward_beds_bed UNIQUE (tenant_id, hospital_id, bed_id)
);
CREATE INDEX idx_ward_beds_scope ON ward_beds (tenant_id, hospital_id);
CREATE INDEX idx_ward_beds_ward_id ON ward_beds (ward_id);

CREATE TABLE emergency_visits (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    er_number VARCHAR(30) NOT NULL,
    patient_id UUID NOT NULL,
    patient_name VARCHAR(200) NOT NULL,
    patient_uhid VARCHAR(30),
    arrival_at TIMESTAMPTZ NOT NULL,
    arrival_mode VARCHAR(40) NOT NULL,
    chief_complaint VARCHAR(500) NOT NULL,
    triage_level VARCHAR(40),
    triage_notes VARCHAR(1000),
    triaged_at TIMESTAMPTZ,
    triaged_by UUID,
    assigned_doctor_id UUID,
    assigned_doctor_name VARCHAR(200),
    bay_number VARCHAR(30),
    status VARCHAR(40) NOT NULL DEFAULT 'WAITING_TRIAGE',
    medico_legal_case BOOLEAN NOT NULL DEFAULT FALSE,
    mlc_number VARCHAR(60),
    police_station VARCHAR(150),
    encounter_id UUID,
    admission_id UUID,
    disposition_at TIMESTAMPTZ,
    disposition_notes VARCHAR(1000),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_emergency_visits_arrival_mode CHECK (arrival_mode IN ('WALK_IN', 'AMBULANCE', 'POLICE', 'REFERRAL', 'OTHER')),
    CONSTRAINT ck_emergency_visits_triage_level CHECK (triage_level IN ('RESUSCITATION', 'EMERGENT', 'URGENT', 'LESS_URGENT', 'NON_URGENT')),
    CONSTRAINT ck_emergency_visits_status CHECK (status IN ('WAITING_TRIAGE', 'TRIAGED', 'UNDER_TREATMENT', 'OBSERVATION', 'ADMITTED', 'DISCHARGED', 'REFERRED', 'LAMA', 'DECEASED')),
    CONSTRAINT uk_emergency_visits_er_number UNIQUE (tenant_id, hospital_id, er_number),
    CONSTRAINT ck_emergency_mlc CHECK (medico_legal_case = FALSE OR mlc_number IS NOT NULL)
);
CREATE INDEX idx_emergency_visits_scope ON emergency_visits (tenant_id, hospital_id, status);
CREATE INDEX idx_emergency_board ON emergency_visits (tenant_id, hospital_id, status, triage_level, arrival_at);

CREATE TABLE admissions (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    admission_number VARCHAR(30) NOT NULL,
    patient_id UUID NOT NULL,
    patient_name VARCHAR(200) NOT NULL,
    patient_uhid VARCHAR(30),
    patient_mrn VARCHAR(30),
    admission_type VARCHAR(40) NOT NULL,
    admission_source VARCHAR(40) NOT NULL,
    encounter_id UUID,
    emergency_visit_id UUID,
    admitting_doctor_id UUID NOT NULL,
    admitting_doctor_name VARCHAR(200) NOT NULL,
    attending_doctor_id UUID NOT NULL,
    attending_doctor_name VARCHAR(200) NOT NULL,
    department_id UUID NOT NULL,
    ward_id UUID NOT NULL REFERENCES wards(id),
    current_bed_id UUID REFERENCES ward_beds(id),
    admitted_at TIMESTAMPTZ NOT NULL,
    expected_discharge_date DATE,
    provisional_diagnosis VARCHAR(500) NOT NULL,
    status VARCHAR(40) NOT NULL DEFAULT 'ADMITTED',
    discharge_type VARCHAR(40),
    discharge_initiated_at TIMESTAMPTZ,
    discharged_at TIMESTAMPTZ,
    final_diagnosis VARCHAR(1000),
    discharge_summary TEXT,
    follow_up_instructions VARCHAR(2000),
    follow_up_date DATE,
    nursing_clearance BOOLEAN NOT NULL DEFAULT FALSE,
    pharmacy_clearance BOOLEAN NOT NULL DEFAULT FALSE,
    billing_clearance BOOLEAN NOT NULL DEFAULT FALSE,
    last_bed_charge_date DATE,
    cancellation_reason VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_admissions_admission_type CHECK (admission_type IN ('ELECTIVE', 'EMERGENCY', 'DAYCARE', 'MATERNITY', 'TRANSFER_IN')),
    CONSTRAINT ck_admissions_admission_source CHECK (admission_source IN ('OPD', 'EMERGENCY', 'DIRECT', 'REFERRAL')),
    CONSTRAINT ck_admissions_status CHECK (status IN ('ADMITTED', 'DISCHARGE_INITIATED', 'DISCHARGED', 'CANCELLED')),
    CONSTRAINT ck_admissions_discharge_type CHECK (discharge_type IN ('ROUTINE', 'LAMA', 'DAMA', 'REFERRED', 'DEATH', 'ABSCONDED')),
    CONSTRAINT uk_admissions_admission_number UNIQUE (tenant_id, hospital_id, admission_number)
);
CREATE INDEX idx_admissions_scope ON admissions (tenant_id, hospital_id, status);
CREATE INDEX idx_admissions_ward_id ON admissions (ward_id);
CREATE INDEX idx_admissions_current_bed_id ON admissions (current_bed_id);
CREATE INDEX idx_admissions_patient ON admissions (tenant_id, hospital_id, patient_id, status);
CREATE INDEX idx_admissions_ward ON admissions (ward_id, status);

CREATE TABLE bed_occupancies (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    admission_id UUID NOT NULL REFERENCES admissions(id),
    ward_bed_id UUID NOT NULL REFERENCES ward_beds(id),
    occupied_at TIMESTAMPTZ NOT NULL,
    released_at TIMESTAMPTZ,
    transfer_reason VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0
);
CREATE INDEX idx_bed_occupancies_scope ON bed_occupancies (tenant_id, hospital_id);
CREATE INDEX idx_bed_occupancies_admission_id ON bed_occupancies (admission_id);
CREATE INDEX idx_bed_occupancies_ward_bed_id ON bed_occupancies (ward_bed_id);

CREATE TABLE nursing_observations (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    admission_id UUID NOT NULL REFERENCES admissions(id),
    observation_type VARCHAR(40) NOT NULL,
    observed_at TIMESTAMPTZ NOT NULL,
    summary VARCHAR(500) NOT NULL,
    details VARCHAR(4000),
    recorded_by UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_nursing_observations_observation_type CHECK (observation_type IN ('VITALS', 'INTAKE_OUTPUT', 'MEDICATION_ADMINISTRATION', 'NURSING_NOTE', 'FALL_RISK', 'PAIN', 'WOUND_CARE'))
);
CREATE INDEX idx_nursing_observations_scope ON nursing_observations (tenant_id, hospital_id);
CREATE INDEX idx_nursing_observations_admission_id ON nursing_observations (admission_id);

CREATE TABLE doctor_rounds (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    admission_id UUID NOT NULL REFERENCES admissions(id),
    doctor_id UUID NOT NULL,
    doctor_name VARCHAR(200) NOT NULL,
    round_at TIMESTAMPTZ NOT NULL,
    findings VARCHAR(4000) NOT NULL,
    plan VARCHAR(4000),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0
);
CREATE INDEX idx_doctor_rounds_scope ON doctor_rounds (tenant_id, hospital_id);
CREATE INDEX idx_doctor_rounds_admission_id ON doctor_rounds (admission_id);
