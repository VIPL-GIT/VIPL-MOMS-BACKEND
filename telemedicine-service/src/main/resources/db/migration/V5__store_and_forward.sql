-- Phase 4: store-and-forward. Files (ECG tracings, X-ray and clinical photographs, reports) sent with a referral for
-- the hub to review later. The bytes live in the central file store (records-service, category TELE_ATTACHMENT);
-- this table holds what the file is, who sent it from which side, and the specialist's finding on it.

CREATE TABLE tele_referral_attachments (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    referral_id UUID NOT NULL REFERENCES tele_referrals (id),
    file_id UUID NOT NULL,
    kind VARCHAR(30) NOT NULL,
    original_filename VARCHAR(255),
    content_type VARCHAR(100) NOT NULL,
    size_bytes BIGINT NOT NULL,
    description VARCHAR(500),
    captured_at TIMESTAMPTZ,
    side VARCHAR(10) NOT NULL,
    hospital_id UUID NOT NULL,
    uploaded_by_staff_id UUID,
    uploaded_by_name VARCHAR(200),
    finding VARCHAR(2000),
    reviewed_by_staff_id UUID,
    reviewed_by_name VARCHAR(200),
    reviewed_at TIMESTAMPTZ,
    removed_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uq_tele_attachment_file UNIQUE (file_id),
    CONSTRAINT ck_tele_attachment_side CHECK (side IN ('SPOKE', 'HUB')),
    CONSTRAINT ck_tele_attachment_kind CHECK (kind IN ('ECG', 'XRAY', 'CLINICAL_PHOTO', 'FUNDUS_PHOTO', 'LAB_REPORT',
        'IMAGING_REPORT', 'PRESCRIPTION', 'DISCHARGE_SUMMARY', 'OTHER'))
);

CREATE INDEX ix_tele_attachments_referral ON tele_referral_attachments (referral_id, created_at) WHERE removed_at IS NULL;

ALTER TABLE tele_referrals
    ADD COLUMN attachment_count INT NOT NULL DEFAULT 0,
    ADD COLUMN unreviewed_count INT NOT NULL DEFAULT 0,
    ADD COLUMN info_request VARCHAR(1000),
    ADD COLUMN info_requested_at TIMESTAMPTZ,
    ADD COLUMN info_provided_at TIMESTAMPTZ;
