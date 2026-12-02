-- Phase 22: ABHA (Ayushman Bharat Health Account) linkage as a separate, verified identity record.
--
-- The UHID and hospital MRNs stay the patient's primary identifiers. An ABHA number / ABHA address is an
-- additional identity that is linked only after verification and staff confirmation. Identifiers are stored
-- encrypted (AES-GCM, application key) with a keyed hash (HMAC-SHA256) for exact lookup and a masked form for
-- display; the plaintext never sits in a column, an index or a log.
--
-- Status values:
--   VERIFICATION_PENDING  entered by hand (or carried over from the old plaintext columns), not yet verified
--   VERIFIED              verified with ABDM (or the mock), demographics matched, awaiting staff confirmation
--   REQUIRES_REVIEW       verified but demographics differ, or the ABHA is linked to another record
--   LINKED                confirmed by staff (or by the patient when everything matched)
--   VERIFICATION_FAILED   verification was attempted and failed
--   REVOKED               link removed; kept for the audit trail
-- "Not linked" is the absence of an open link.

CREATE TABLE patient_abha_links (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID,
    patient_id UUID NOT NULL REFERENCES patients(id),
    abha_number_cipher VARCHAR(200),
    abha_number_hash VARCHAR(64),
    abha_number_masked VARCHAR(30),
    abha_address_cipher VARCHAR(400),
    abha_address_hash VARCHAR(64),
    abha_address_masked VARCHAR(120),
    status VARCHAR(30) NOT NULL,
    source VARCHAR(30) NOT NULL,
    environment VARCHAR(20) NOT NULL DEFAULT 'NONE',
    verification_id UUID,
    verification_method VARCHAR(40),
    abdm_name_cipher VARCHAR(600),
    abdm_gender VARCHAR(10),
    abdm_birth_year INTEGER,
    match_summary VARCHAR(400),
    review_reason VARCHAR(500),
    verified_at TIMESTAMPTZ,
    linked_at TIMESTAMPTZ,
    linked_by UUID,
    revoked_at TIMESTAMPTZ,
    revoked_by UUID,
    revoke_reason VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_abha_links_status CHECK (status IN ('VERIFICATION_PENDING', 'VERIFIED', 'REQUIRES_REVIEW', 'LINKED',
                                                      'VERIFICATION_FAILED', 'REVOKED')),
    CONSTRAINT ck_abha_links_source CHECK (source IN ('MANUAL_ENTRY', 'LEGACY_ENTRY', 'ABDM_OTP', 'ABDM_PROFILE_SHARE',
                                                      'ABDM_QR', 'PATIENT_APP')),
    CONSTRAINT ck_abha_links_environment CHECK (environment IN ('NONE', 'MOCK', 'SANDBOX', 'PRODUCTION')),
    CONSTRAINT ck_abha_links_identifier CHECK (abha_number_hash IS NOT NULL OR abha_address_hash IS NOT NULL)
);

-- One open link per patient (pending, verified, under review or linked).
CREATE UNIQUE INDEX uk_abha_links_open_patient ON patient_abha_links (tenant_id, patient_id)
    WHERE status IN ('VERIFICATION_PENDING', 'VERIFIED', 'REQUIRES_REVIEW', 'LINKED');
-- A confirmed ABHA identifies one patient record in the organisation.
CREATE UNIQUE INDEX uk_abha_links_number ON patient_abha_links (tenant_id, abha_number_hash)
    WHERE status = 'LINKED' AND abha_number_hash IS NOT NULL;
CREATE UNIQUE INDEX uk_abha_links_address ON patient_abha_links (tenant_id, abha_address_hash)
    WHERE status = 'LINKED' AND abha_address_hash IS NOT NULL;
CREATE INDEX idx_abha_links_number_hash ON patient_abha_links (tenant_id, abha_number_hash) WHERE abha_number_hash IS NOT NULL;
CREATE INDEX idx_abha_links_address_hash ON patient_abha_links (tenant_id, abha_address_hash) WHERE abha_address_hash IS NOT NULL;
CREATE INDEX idx_abha_links_patient ON patient_abha_links (patient_id, created_at DESC);
-- One verification produces at most one link.
CREATE UNIQUE INDEX uk_abha_links_verification ON patient_abha_links (verification_id) WHERE verification_id IS NOT NULL;

CREATE TABLE patient_abha_link_events (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID,
    link_id UUID NOT NULL REFERENCES patient_abha_links(id),
    patient_id UUID NOT NULL,
    action VARCHAR(40) NOT NULL,
    from_status VARCHAR(30),
    to_status VARCHAR(30),
    actor_id UUID,
    actor_name VARCHAR(150),
    note VARCHAR(500),
    occurred_at TIMESTAMPTZ NOT NULL
);
CREATE INDEX idx_abha_link_events_patient ON patient_abha_link_events (patient_id, occurred_at DESC);
CREATE INDEX idx_abha_link_events_link ON patient_abha_link_events (link_id, occurred_at);

-- The old plaintext columns are emptied by the application at start-up (AbhaLegacyMigration), which moves each
-- value into an encrypted VERIFICATION_PENDING link. Partial-match (trigram) search on ABHA numbers is removed:
-- ABHA lookup is exact only.
DROP INDEX IF EXISTS idx_patients_abha_trgm;
COMMENT ON COLUMN patients.abha_number IS 'Deprecated (Phase 22): moved to patient_abha_links (encrypted); kept empty.';
COMMENT ON COLUMN patients.abha_address IS 'Deprecated (Phase 22): moved to patient_abha_links (encrypted); kept empty.';
