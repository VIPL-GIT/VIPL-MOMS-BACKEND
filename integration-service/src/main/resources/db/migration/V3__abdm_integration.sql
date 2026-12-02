-- Phase 22: ABDM (Ayushman Bharat Digital Mission) integration boundary.
--
-- Everything that talks to ABDM lives in integration-service: per-hospital settings, ABHA verification sessions,
-- Scan & Share arrivals, HIP care contexts, HIU consent requests / artefacts and the external records they unlock,
-- an inbound-callback log (idempotency and replay protection) and an activity log.
-- Identifiers and shared demographics are stored encrypted (AES-GCM, MOMS_INTEGRATION_ENCRYPTION_KEY); lookups use
-- keyed hashes. No OTP, Aadhaar number, biometric or client secret is ever stored.
-- environment: MOCK rows are produced by the clearly labelled simulator and are never government-verified.

CREATE TABLE abdm_settings (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    environment VARCHAR(20) NOT NULL DEFAULT 'DISABLED',
    hip_id VARCHAR(60),
    hip_name VARCHAR(200),
    hiu_id VARCHAR(60),
    abha_verification_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    abha_creation_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    scan_share_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    hip_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    hiu_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    default_consent_days INTEGER NOT NULL DEFAULT 30,
    notes VARCHAR(1000),
    last_check_at TIMESTAMPTZ,
    last_check_state VARCHAR(30),
    last_check_message VARCHAR(300),
    last_success_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_abdm_settings_environment CHECK (environment IN ('DISABLED', 'MOCK', 'SANDBOX', 'PRODUCTION')),
    CONSTRAINT ck_abdm_settings_consent_days CHECK (default_consent_days BETWEEN 1 AND 365),
    CONSTRAINT uk_abdm_settings_hospital UNIQUE (tenant_id, hospital_id)
);

CREATE TABLE abdm_verifications (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID,
    patient_id UUID,
    method VARCHAR(30) NOT NULL,
    environment VARCHAR(20) NOT NULL,
    identifier_masked VARCHAR(120),
    destination_masked VARCHAR(60),
    gateway_txn_cipher VARCHAR(600),
    status VARCHAR(20) NOT NULL,
    attempts INTEGER NOT NULL DEFAULT 0,
    profile_cipher TEXT,
    failure_reason VARCHAR(300),
    expires_at TIMESTAMPTZ NOT NULL,
    verified_at TIMESTAMPTZ,
    consumed_at TIMESTAMPTZ,
    consumed_patient_id UUID,
    initiated_by UUID,
    initiated_by_patient_app BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_abdm_verifications_method CHECK (method IN ('ABHA_MOBILE_OTP', 'ABHA_AADHAAR_OTP', 'SCAN_SHARE', 'MOCK_CREATE')),
    CONSTRAINT ck_abdm_verifications_status CHECK (status IN ('OTP_SENT', 'VERIFIED', 'FAILED', 'EXPIRED', 'CONSUMED')),
    CONSTRAINT ck_abdm_verifications_environment CHECK (environment IN ('MOCK', 'SANDBOX', 'PRODUCTION'))
);
CREATE INDEX idx_abdm_verifications_scope ON abdm_verifications (tenant_id, hospital_id, created_at DESC);
CREATE INDEX idx_abdm_verifications_expiry ON abdm_verifications (status, expires_at);

CREATE TABLE abdm_scan_share_tokens (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    counter_code VARCHAR(40),
    token_number VARCHAR(20) NOT NULL,
    token_date DATE NOT NULL,
    gateway_request_id VARCHAR(80) NOT NULL,
    environment VARCHAR(20) NOT NULL,
    verification_id UUID NOT NULL REFERENCES abdm_verifications(id),
    display_name_cipher VARCHAR(600),
    abha_address_masked VARCHAR(120),
    abha_number_masked VARCHAR(30),
    gender VARCHAR(10),
    year_of_birth INTEGER,
    status VARCHAR(20) NOT NULL DEFAULT 'WAITING',
    matched_patient_id UUID,
    handled_by UUID,
    handled_at TIMESTAMPTZ,
    received_at TIMESTAMPTZ NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_abdm_tokens_status CHECK (status IN ('WAITING', 'LINKED', 'REGISTERED', 'DISMISSED', 'EXPIRED')),
    CONSTRAINT uk_abdm_tokens_request UNIQUE (tenant_id, hospital_id, gateway_request_id),
    CONSTRAINT uk_abdm_tokens_number UNIQUE (hospital_id, token_date, token_number)
);
CREATE INDEX idx_abdm_tokens_queue ON abdm_scan_share_tokens (tenant_id, hospital_id, status, received_at DESC);

CREATE TABLE abdm_callbacks (
    id UUID PRIMARY KEY,
    tenant_id UUID,
    hospital_id UUID,
    path VARCHAR(200) NOT NULL,
    request_id VARCHAR(80) NOT NULL,
    request_timestamp TIMESTAMPTZ,
    environment VARCHAR(20) NOT NULL,
    status VARCHAR(20) NOT NULL,
    detail VARCHAR(500),
    received_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT ck_abdm_callbacks_status CHECK (status IN ('ACCEPTED', 'DUPLICATE', 'REJECTED')),
    CONSTRAINT uk_abdm_callbacks_request UNIQUE (path, request_id)
);

CREATE TABLE abdm_care_contexts (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    patient_id UUID NOT NULL,
    reference VARCHAR(80) NOT NULL,
    display VARCHAR(200) NOT NULL,
    hi_type VARCHAR(40) NOT NULL,
    source_service VARCHAR(60) NOT NULL,
    source_event_type VARCHAR(60) NOT NULL,
    source_entity_type VARCHAR(60),
    source_entity_id UUID,
    encounter_id UUID,
    record_date TIMESTAMPTZ NOT NULL,
    link_status VARCHAR(20) NOT NULL DEFAULT 'NOT_LINKED',
    environment VARCHAR(20),
    linked_at TIMESTAMPTZ,
    link_error VARCHAR(300),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_abdm_cc_hi_type CHECK (hi_type IN ('OPConsultation', 'Prescription', 'DiagnosticReport', 'DischargeSummary',
                                                     'ImmunizationRecord', 'HealthDocumentRecord', 'WellnessRecord')),
    CONSTRAINT ck_abdm_cc_link_status CHECK (link_status IN ('NOT_LINKED', 'LINKED', 'FAILED')),
    CONSTRAINT uk_abdm_cc_reference UNIQUE (tenant_id, hospital_id, reference)
);
CREATE INDEX idx_abdm_cc_patient ON abdm_care_contexts (tenant_id, hospital_id, patient_id, record_date DESC);

CREATE TABLE abdm_consent_requests (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    patient_id UUID NOT NULL,
    environment VARCHAR(20) NOT NULL,
    purpose_code VARCHAR(20) NOT NULL,
    hi_types VARCHAR(300) NOT NULL,
    date_from DATE NOT NULL,
    date_to DATE NOT NULL,
    data_erase_at TIMESTAMPTZ NOT NULL,
    status VARCHAR(20) NOT NULL,
    gateway_request_id VARCHAR(80),
    gateway_consent_request_id VARCHAR(80),
    requested_by UUID,
    requested_by_name VARCHAR(150),
    reason VARCHAR(500),
    status_reason VARCHAR(300),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_abdm_consent_purpose CHECK (purpose_code IN ('CAREMGT', 'BTG', 'PUBHLTH', 'HPAYMT', 'DSRCH', 'PATRQT')),
    CONSTRAINT ck_abdm_consent_status CHECK (status IN ('REQUESTED', 'GRANTED', 'DENIED', 'EXPIRED', 'REVOKED', 'FAILED', 'CANCELLED')),
    CONSTRAINT ck_abdm_consent_dates CHECK (date_from <= date_to)
);
CREATE INDEX idx_abdm_consent_patient ON abdm_consent_requests (tenant_id, hospital_id, patient_id, created_at DESC);

CREATE TABLE abdm_consent_artefacts (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    consent_request_id UUID NOT NULL REFERENCES abdm_consent_requests(id),
    artefact_ref VARCHAR(80) NOT NULL,
    source_hip_id VARCHAR(60) NOT NULL,
    source_hip_name VARCHAR(200),
    hi_types VARCHAR(300) NOT NULL,
    access_from DATE NOT NULL,
    access_to DATE NOT NULL,
    data_erase_at TIMESTAMPTZ NOT NULL,
    status VARCHAR(20) NOT NULL,
    simulated BOOLEAN NOT NULL DEFAULT FALSE,
    granted_at TIMESTAMPTZ NOT NULL,
    revoked_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_abdm_artefact_status CHECK (status IN ('GRANTED', 'EXPIRED', 'REVOKED')),
    CONSTRAINT uk_abdm_artefact_ref UNIQUE (tenant_id, artefact_ref)
);
CREATE INDEX idx_abdm_artefacts_request ON abdm_consent_artefacts (consent_request_id);
CREATE INDEX idx_abdm_artefacts_expiry ON abdm_consent_artefacts (status, data_erase_at);

CREATE TABLE abdm_external_records (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    patient_id UUID NOT NULL,
    artefact_id UUID NOT NULL REFERENCES abdm_consent_artefacts(id),
    source_hip_id VARCHAR(60) NOT NULL,
    source_hip_name VARCHAR(200),
    care_context_reference VARCHAR(120),
    hi_type VARCHAR(40) NOT NULL,
    title VARCHAR(300) NOT NULL,
    record_date DATE,
    content_cipher TEXT,
    status VARCHAR(20) NOT NULL DEFAULT 'AVAILABLE',
    simulated BOOLEAN NOT NULL DEFAULT FALSE,
    received_at TIMESTAMPTZ NOT NULL,
    purged_at TIMESTAMPTZ,
    purge_reason VARCHAR(200),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_abdm_records_status CHECK (status IN ('AVAILABLE', 'PURGED')),
    CONSTRAINT ck_abdm_records_content CHECK ((status = 'AVAILABLE') = (content_cipher IS NOT NULL)),
    CONSTRAINT uk_abdm_records_context UNIQUE (artefact_id, care_context_reference)
);
CREATE INDEX idx_abdm_records_patient ON abdm_external_records (tenant_id, hospital_id, patient_id, record_date DESC);

CREATE TABLE abdm_activity (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID,
    patient_id UUID,
    action VARCHAR(60) NOT NULL,
    outcome VARCHAR(20) NOT NULL,
    environment VARCHAR(20) NOT NULL,
    detail VARCHAR(500),
    actor_id UUID,
    actor_name VARCHAR(150),
    occurred_at TIMESTAMPTZ NOT NULL
);
CREATE INDEX idx_abdm_activity_scope ON abdm_activity (tenant_id, hospital_id, occurred_at DESC);
CREATE INDEX idx_abdm_activity_patient ON abdm_activity (tenant_id, patient_id, occurred_at DESC);
