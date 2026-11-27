-- healthcare-consumer-service: domain schema (generated from the service domain spec; reviewed and versioned).

CREATE TABLE patients (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    uhid VARCHAR(30) NOT NULL,
    first_name VARCHAR(80) NOT NULL,
    middle_name VARCHAR(80),
    last_name VARCHAR(80),
    gender VARCHAR(40) NOT NULL,
    date_of_birth DATE,
    date_of_birth_estimated BOOLEAN NOT NULL DEFAULT FALSE,
    blood_group VARCHAR(40) DEFAULT 'UNKNOWN',
    marital_status VARCHAR(40),
    mobile VARCHAR(10),
    alternate_mobile VARCHAR(10),
    email VARCHAR(200),
    abha_number VARCHAR(14),
    abha_address VARCHAR(100),
    identity_document_type VARCHAR(40),
    identity_document_last4 VARCHAR(4),
    address_line1 VARCHAR(250),
    address_line2 VARCHAR(250),
    city VARCHAR(100),
    district VARCHAR(100),
    state VARCHAR(100),
    postal_code VARCHAR(6),
    country VARCHAR(60),
    preferred_language VARCHAR(40),
    occupation VARCHAR(100),
    confidential BOOLEAN NOT NULL DEFAULT FALSE,
    status VARCHAR(40) NOT NULL DEFAULT 'ACTIVE',
    merged_into_patient_id UUID,
    deceased_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_patients_gender CHECK (gender IN ('MALE', 'FEMALE', 'OTHER', 'UNKNOWN')),
    CONSTRAINT ck_patients_blood_group CHECK (blood_group IN ('A_POS', 'A_NEG', 'B_POS', 'B_NEG', 'AB_POS', 'AB_NEG', 'O_POS', 'O_NEG', 'UNKNOWN')),
    CONSTRAINT ck_patients_marital_status CHECK (marital_status IN ('SINGLE', 'MARRIED', 'DIVORCED', 'WIDOWED', 'SEPARATED', 'UNKNOWN')),
    CONSTRAINT ck_patients_identity_document_type CHECK (identity_document_type IN ('AADHAAR', 'PAN', 'PASSPORT', 'VOTER_ID', 'DRIVING_LICENCE', 'RATION_CARD', 'OTHER')),
    CONSTRAINT ck_patients_status CHECK (status IN ('ACTIVE', 'INACTIVE', 'MERGED', 'DECEASED')),
    CONSTRAINT uk_patients_uhid UNIQUE (tenant_id, uhid)
);
CREATE INDEX idx_patients_scope ON patients (tenant_id, status);
CREATE INDEX idx_patients_mobile ON patients (tenant_id, mobile);
CREATE INDEX idx_patients_name ON patients (tenant_id, lower(first_name), lower(last_name));
CREATE INDEX idx_patients_dob ON patients (tenant_id, date_of_birth);

CREATE TABLE patient_registrations (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    patient_id UUID NOT NULL REFERENCES patients(id),
    mrn VARCHAR(30) NOT NULL,
    registration_type VARCHAR(40) NOT NULL,
    registered_at TIMESTAMPTZ NOT NULL,
    status VARCHAR(40) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_patient_registrations_registration_type CHECK (registration_type IN ('WALK_IN', 'OPD', 'EMERGENCY', 'IPD', 'ONLINE', 'REFERRAL')),
    CONSTRAINT ck_patient_registrations_status CHECK (status IN ('ACTIVE', 'INACTIVE')),
    CONSTRAINT uk_patient_registrations_patient UNIQUE (tenant_id, hospital_id, patient_id),
    CONSTRAINT uk_patient_registrations_mrn UNIQUE (tenant_id, hospital_id, mrn)
);
CREATE INDEX idx_patient_registrations_scope ON patient_registrations (tenant_id, hospital_id);
CREATE INDEX idx_patient_registrations_patient_id ON patient_registrations (patient_id);

CREATE TABLE patient_contacts (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    patient_id UUID NOT NULL REFERENCES patients(id),
    contact_type VARCHAR(40) NOT NULL,
    full_name VARCHAR(150) NOT NULL,
    relationship VARCHAR(40) NOT NULL,
    mobile VARCHAR(10) NOT NULL,
    email VARCHAR(200),
    address VARCHAR(300),
    legal_guardian BOOLEAN NOT NULL DEFAULT FALSE,
    primary_contact BOOLEAN NOT NULL DEFAULT FALSE,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_patient_contacts_contact_type CHECK (contact_type IN ('EMERGENCY', 'GUARDIAN', 'NEXT_OF_KIN', 'FAMILY', 'ATTENDANT')),
    CONSTRAINT ck_patient_contacts_relationship CHECK (relationship IN ('SPOUSE', 'PARENT', 'CHILD', 'SIBLING', 'GRANDPARENT', 'RELATIVE', 'FRIEND', 'LEGAL_GUARDIAN', 'OTHER'))
);
CREATE INDEX idx_patient_contacts_scope ON patient_contacts (tenant_id);
CREATE INDEX idx_patient_contacts_patient_id ON patient_contacts (patient_id);

CREATE TABLE patient_consents (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    patient_id UUID NOT NULL REFERENCES patients(id),
    recorded_hospital_id UUID NOT NULL,
    consent_type VARCHAR(40) NOT NULL,
    status VARCHAR(40) NOT NULL DEFAULT 'GRANTED',
    granted_by_name VARCHAR(150) NOT NULL,
    granted_by_relationship VARCHAR(40),
    purpose VARCHAR(500) NOT NULL,
    granted_at TIMESTAMPTZ NOT NULL,
    valid_until DATE,
    withdrawn_at TIMESTAMPTZ,
    withdrawal_reason VARCHAR(500),
    document_reference VARCHAR(300),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_patient_consents_consent_type CHECK (consent_type IN ('GENERAL_TREATMENT', 'DATA_SHARING_ABDM', 'DATA_SHARING_INSURER', 'RESEARCH', 'SMS_COMMUNICATION', 'EMAIL_COMMUNICATION', 'WHATSAPP_COMMUNICATION', 'TELECONSULTATION')),
    CONSTRAINT ck_patient_consents_status CHECK (status IN ('GRANTED', 'WITHDRAWN', 'EXPIRED')),
    CONSTRAINT ck_patient_consents_granted_by_relationship CHECK (granted_by_relationship IN ('SPOUSE', 'PARENT', 'CHILD', 'SIBLING', 'GRANDPARENT', 'RELATIVE', 'FRIEND', 'LEGAL_GUARDIAN', 'OTHER'))
);
CREATE INDEX idx_patient_consents_scope ON patient_consents (tenant_id);
CREATE INDEX idx_patient_consents_patient_id ON patient_consents (patient_id);
