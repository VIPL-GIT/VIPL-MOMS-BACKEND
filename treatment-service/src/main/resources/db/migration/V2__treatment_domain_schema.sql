-- treatment-service: domain schema (generated from the service domain spec; reviewed and versioned).

CREATE TABLE encounters (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    encounter_number VARCHAR(30) NOT NULL,
    patient_id UUID NOT NULL,
    patient_name VARCHAR(200) NOT NULL,
    patient_uhid VARCHAR(30),
    patient_mrn VARCHAR(30),
    patient_gender VARCHAR(20),
    patient_date_of_birth DATE,
    encounter_type VARCHAR(40) NOT NULL,
    status VARCHAR(40) NOT NULL DEFAULT 'IN_PROGRESS',
    appointment_id UUID,
    admission_id UUID,
    department_id UUID NOT NULL,
    doctor_id UUID NOT NULL,
    doctor_name VARCHAR(200) NOT NULL,
    started_at TIMESTAMPTZ NOT NULL,
    completed_at TIMESTAMPTZ,
    chief_complaint VARCHAR(1000),
    history_of_present_illness TEXT,
    examination_notes TEXT,
    clinical_notes TEXT,
    follow_up_date DATE,
    follow_up_instructions VARCHAR(2000),
    cancellation_reason VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_encounters_encounter_type CHECK (encounter_type IN ('OPD', 'EMERGENCY', 'IPD', 'DAYCARE', 'TELECONSULTATION')),
    CONSTRAINT ck_encounters_status CHECK (status IN ('IN_PROGRESS', 'COMPLETED', 'CANCELLED')),
    CONSTRAINT uk_encounters_encounter_number UNIQUE (tenant_id, hospital_id, encounter_number)
);
CREATE INDEX idx_encounters_scope ON encounters (tenant_id, hospital_id, status);
CREATE INDEX idx_encounters_patient ON encounters (tenant_id, hospital_id, patient_id, started_at);
CREATE INDEX idx_encounters_doctor ON encounters (tenant_id, hospital_id, doctor_id, status);

CREATE TABLE encounter_note_revisions (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    encounter_id UUID NOT NULL REFERENCES encounters(id),
    field_name VARCHAR(60) NOT NULL,
    previous_text TEXT,
    new_text TEXT,
    amendment BOOLEAN NOT NULL DEFAULT FALSE,
    reason VARCHAR(500),
    revised_by UUID,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0
);
CREATE INDEX idx_encounter_note_revisions_scope ON encounter_note_revisions (tenant_id, hospital_id);
CREATE INDEX idx_encounter_note_revisions_encounter_id ON encounter_note_revisions (encounter_id);

CREATE TABLE vital_signs (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    encounter_id UUID NOT NULL REFERENCES encounters(id),
    patient_id UUID NOT NULL,
    recorded_at TIMESTAMPTZ NOT NULL,
    temperature_celsius NUMERIC(4,1),
    pulse_rate INTEGER,
    respiratory_rate INTEGER,
    systolic_bp INTEGER,
    diastolic_bp INTEGER,
    spo2_percent INTEGER,
    height_cm NUMERIC(5,1),
    weight_kg NUMERIC(5,2),
    bmi NUMERIC(5,2),
    pain_score INTEGER,
    blood_glucose_mg_dl INTEGER,
    notes VARCHAR(500),
    recorded_by UUID,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_vital_signs_temperature_celsius_min CHECK (temperature_celsius IS NULL OR temperature_celsius >= 25),
    CONSTRAINT ck_vital_signs_pulse_rate_min CHECK (pulse_rate IS NULL OR pulse_rate >= 20),
    CONSTRAINT ck_vital_signs_respiratory_rate_min CHECK (respiratory_rate IS NULL OR respiratory_rate >= 4),
    CONSTRAINT ck_vital_signs_systolic_bp_min CHECK (systolic_bp IS NULL OR systolic_bp >= 40),
    CONSTRAINT ck_vital_signs_diastolic_bp_min CHECK (diastolic_bp IS NULL OR diastolic_bp >= 20),
    CONSTRAINT ck_vital_signs_spo2_percent_min CHECK (spo2_percent IS NULL OR spo2_percent >= 30),
    CONSTRAINT ck_vital_signs_height_cm_min CHECK (height_cm IS NULL OR height_cm >= 20),
    CONSTRAINT ck_vital_signs_weight_kg_min CHECK (weight_kg IS NULL OR weight_kg >= 0.3),
    CONSTRAINT ck_vital_signs_pain_score_min CHECK (pain_score IS NULL OR pain_score >= 0),
    CONSTRAINT ck_vital_signs_blood_glucose_mg_dl_min CHECK (blood_glucose_mg_dl IS NULL OR blood_glucose_mg_dl >= 10),
    CONSTRAINT ck_vital_signs_bp CHECK (systolic_bp IS NULL OR diastolic_bp IS NULL OR systolic_bp > diastolic_bp)
);
CREATE INDEX idx_vital_signs_scope ON vital_signs (tenant_id, hospital_id);
CREATE INDEX idx_vital_signs_encounter_id ON vital_signs (encounter_id);

CREATE TABLE diagnoses (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    encounter_id UUID NOT NULL REFERENCES encounters(id),
    patient_id UUID NOT NULL,
    icd10_code VARCHAR(10),
    description VARCHAR(500) NOT NULL,
    diagnosis_type VARCHAR(40) NOT NULL,
    primary_diagnosis BOOLEAN NOT NULL DEFAULT FALSE,
    status VARCHAR(40) NOT NULL DEFAULT 'ACTIVE',
    notes VARCHAR(1000),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_diagnoses_diagnosis_type CHECK (diagnosis_type IN ('PROVISIONAL', 'FINAL', 'DIFFERENTIAL')),
    CONSTRAINT ck_diagnoses_status CHECK (status IN ('ACTIVE', 'RESOLVED', 'ENTERED_IN_ERROR'))
);
CREATE INDEX idx_diagnoses_scope ON diagnoses (tenant_id, hospital_id);
CREATE INDEX idx_diagnoses_encounter_id ON diagnoses (encounter_id);

CREATE TABLE clinical_orders (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    order_number VARCHAR(30) NOT NULL,
    encounter_id UUID NOT NULL REFERENCES encounters(id),
    patient_id UUID NOT NULL,
    order_type VARCHAR(40) NOT NULL,
    service_id UUID NOT NULL,
    service_code VARCHAR(40),
    service_name VARCHAR(200) NOT NULL,
    priority VARCHAR(40) NOT NULL,
    status VARCHAR(40) NOT NULL DEFAULT 'ORDERED',
    clinical_notes VARCHAR(1000),
    ordered_by UUID NOT NULL,
    ordered_at TIMESTAMPTZ NOT NULL,
    completed_at TIMESTAMPTZ,
    result_summary VARCHAR(1000),
    cancellation_reason VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_clinical_orders_order_type CHECK (order_type IN ('LAB', 'RADIOLOGY', 'PROCEDURE', 'NURSING', 'DIET')),
    CONSTRAINT ck_clinical_orders_priority CHECK (priority IN ('ROUTINE', 'URGENT', 'STAT')),
    CONSTRAINT ck_clinical_orders_status CHECK (status IN ('ORDERED', 'IN_PROGRESS', 'COMPLETED', 'CANCELLED')),
    CONSTRAINT uk_clinical_orders_order_number UNIQUE (tenant_id, hospital_id, order_number)
);
CREATE INDEX idx_clinical_orders_scope ON clinical_orders (tenant_id, hospital_id, status);
CREATE INDEX idx_clinical_orders_encounter_id ON clinical_orders (encounter_id);

CREATE TABLE prescriptions (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    prescription_number VARCHAR(30) NOT NULL,
    encounter_id UUID NOT NULL REFERENCES encounters(id),
    patient_id UUID NOT NULL,
    patient_name VARCHAR(200) NOT NULL,
    patient_uhid VARCHAR(30),
    prescriber_id UUID NOT NULL,
    prescriber_name VARCHAR(200) NOT NULL,
    status VARCHAR(40) NOT NULL DEFAULT 'ISSUED',
    issued_at TIMESTAMPTZ NOT NULL,
    notes VARCHAR(1000),
    allergy_override_reason VARCHAR(500),
    cancellation_reason VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_prescriptions_status CHECK (status IN ('ISSUED', 'PARTIALLY_DISPENSED', 'DISPENSED', 'CANCELLED')),
    CONSTRAINT uk_prescriptions_prescription_number UNIQUE (tenant_id, hospital_id, prescription_number)
);
CREATE INDEX idx_prescriptions_scope ON prescriptions (tenant_id, hospital_id, status);
CREATE INDEX idx_prescriptions_encounter_id ON prescriptions (encounter_id);

CREATE TABLE prescription_items (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    prescription_id UUID NOT NULL REFERENCES prescriptions(id),
    medicine_id UUID NOT NULL,
    medicine_name VARCHAR(200) NOT NULL,
    generic_name VARCHAR(200),
    strength VARCHAR(60),
    dosage_form VARCHAR(40),
    dose VARCHAR(60) NOT NULL,
    route VARCHAR(40) NOT NULL,
    frequency VARCHAR(60) NOT NULL,
    duration_days INTEGER,
    quantity INTEGER NOT NULL,
    dispensed_quantity INTEGER NOT NULL DEFAULT 0,
    instructions VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_prescription_items_route CHECK (route IN ('ORAL', 'IV', 'IM', 'SC', 'TOPICAL', 'INHALATION', 'SUBLINGUAL', 'RECTAL', 'OPHTHALMIC', 'OTIC', 'NASAL', 'OTHER')),
    CONSTRAINT ck_prescription_items_duration_days_min CHECK (duration_days IS NULL OR duration_days >= 1),
    CONSTRAINT ck_prescription_items_quantity_min CHECK (quantity IS NULL OR quantity >= 1),
    CONSTRAINT ck_prescription_items_dispensed_quantity_min CHECK (dispensed_quantity IS NULL OR dispensed_quantity >= 0),
    CONSTRAINT ck_prescription_items_dispensed CHECK (dispensed_quantity <= quantity)
);
CREATE INDEX idx_prescription_items_scope ON prescription_items (tenant_id, hospital_id);
CREATE INDEX idx_prescription_items_prescription_id ON prescription_items (prescription_id);

CREATE TABLE treatment_plans (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    encounter_id UUID NOT NULL REFERENCES encounters(id),
    patient_id UUID NOT NULL,
    plan TEXT NOT NULL,
    goals VARCHAR(2000),
    start_date DATE NOT NULL,
    end_date DATE,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_treatment_plans_dates CHECK (end_date IS NULL OR end_date >= start_date)
);
CREATE INDEX idx_treatment_plans_scope ON treatment_plans (tenant_id, hospital_id);
CREATE INDEX idx_treatment_plans_encounter_id ON treatment_plans (encounter_id);

CREATE TABLE referrals (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    encounter_id UUID NOT NULL REFERENCES encounters(id),
    patient_id UUID NOT NULL,
    referral_type VARCHAR(40) NOT NULL,
    to_department_id UUID,
    to_doctor_id UUID,
    external_facility VARCHAR(250),
    reason VARCHAR(1000) NOT NULL,
    priority VARCHAR(40) NOT NULL,
    status VARCHAR(40) NOT NULL DEFAULT 'OPEN',
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_referrals_referral_type CHECK (referral_type IN ('INTERNAL', 'EXTERNAL')),
    CONSTRAINT ck_referrals_priority CHECK (priority IN ('ROUTINE', 'URGENT', 'STAT')),
    CONSTRAINT ck_referrals_status CHECK (status IN ('OPEN', 'ACCEPTED', 'COMPLETED', 'DECLINED', 'CANCELLED')),
    CONSTRAINT ck_referrals_target CHECK ((referral_type = 'INTERNAL' AND (to_department_id IS NOT NULL OR to_doctor_id IS NOT NULL)) OR (referral_type = 'EXTERNAL' AND external_facility IS NOT NULL))
);
CREATE INDEX idx_referrals_scope ON referrals (tenant_id, hospital_id);
CREATE INDEX idx_referrals_encounter_id ON referrals (encounter_id);

CREATE TABLE surgery_bookings (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    surgery_number VARCHAR(30) NOT NULL,
    patient_id UUID NOT NULL,
    patient_name VARCHAR(200) NOT NULL,
    patient_uhid VARCHAR(30),
    encounter_id UUID,
    admission_id UUID,
    procedure_service_id UUID NOT NULL,
    procedure_name VARCHAR(250) NOT NULL,
    surgeon_id UUID NOT NULL,
    surgeon_name VARCHAR(200) NOT NULL,
    anaesthetist_id UUID,
    anaesthesia_type VARCHAR(40) NOT NULL,
    theatre_name VARCHAR(100) NOT NULL,
    scheduled_start TIMESTAMPTZ NOT NULL,
    scheduled_end TIMESTAMPTZ NOT NULL,
    status VARCHAR(40) NOT NULL DEFAULT 'SCHEDULED',
    consent_verified BOOLEAN NOT NULL DEFAULT FALSE,
    site_marked BOOLEAN NOT NULL DEFAULT FALSE,
    pre_op_checklist_complete BOOLEAN NOT NULL DEFAULT FALSE,
    actual_start TIMESTAMPTZ,
    actual_end TIMESTAMPTZ,
    operative_notes TEXT,
    post_op_instructions VARCHAR(2000),
    cancellation_reason VARCHAR(500),
    charge_posted BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_surgery_bookings_anaesthesia_type CHECK (anaesthesia_type IN ('GENERAL', 'SPINAL', 'EPIDURAL', 'REGIONAL', 'LOCAL', 'SEDATION', 'NONE')),
    CONSTRAINT ck_surgery_bookings_status CHECK (status IN ('SCHEDULED', 'PRE_OP_CLEARED', 'IN_PROGRESS', 'COMPLETED', 'CANCELLED', 'POSTPONED')),
    CONSTRAINT uk_surgery_bookings_surgery_number UNIQUE (tenant_id, hospital_id, surgery_number),
    CONSTRAINT ck_surgery_bookings_window CHECK (scheduled_end > scheduled_start)
);
CREATE INDEX idx_surgery_bookings_scope ON surgery_bookings (tenant_id, hospital_id, status);
CREATE INDEX idx_surgery_bookings_theatre ON surgery_bookings (tenant_id, hospital_id, theatre_name, scheduled_start);
