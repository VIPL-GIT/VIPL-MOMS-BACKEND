-- Phase 6: MOMS Patient app. An app account (auth user) sees a hospital patient record only through a verified link.
CREATE TABLE patient_app_links (
    id                  UUID PRIMARY KEY,
    tenant_id           UUID         NOT NULL,
    patient_id          UUID         NOT NULL REFERENCES patients(id),
    user_account_id     UUID         NOT NULL,
    relationship        VARCHAR(20)  NOT NULL,
    status              VARCHAR(20)  NOT NULL,
    verification_method VARCHAR(20)  NOT NULL,
    linked_at           TIMESTAMPTZ  NOT NULL,
    revoked_at          TIMESTAMPTZ,
    revoked_reason      VARCHAR(100),
    created_at          TIMESTAMPTZ  NOT NULL,
    updated_at          TIMESTAMPTZ  NOT NULL,
    version             BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT ck_patient_app_link_relationship CHECK (relationship IN ('SELF','GUARDIAN')),
    CONSTRAINT ck_patient_app_link_status CHECK (status IN ('ACTIVE','REVOKED')),
    CONSTRAINT ck_patient_app_link_method CHECK (verification_method IN ('MOBILE_OTP','FRONT_DESK'))
);
CREATE UNIQUE INDEX ux_patient_app_link_active ON patient_app_links (patient_id, user_account_id) WHERE status = 'ACTIVE';
CREATE INDEX ix_patient_app_link_user ON patient_app_links (user_account_id) WHERE status = 'ACTIVE';
CREATE INDEX ix_patient_app_link_patient ON patient_app_links (patient_id) WHERE status = 'ACTIVE';

-- One-time codes sent to the mobile number on the hospital record. Only a hash is stored. Failed look-ups are
-- recorded too (patient_id NULL), so guessing counts against the hourly limit.
CREATE TABLE patient_link_challenges (
    id              UUID PRIMARY KEY,
    tenant_id       UUID         NOT NULL,
    patient_id      UUID         REFERENCES patients(id),
    user_account_id UUID         NOT NULL,
    otp_hash        VARCHAR(64)  NOT NULL,
    attempts        INTEGER      NOT NULL DEFAULT 0,
    max_attempts    INTEGER      NOT NULL DEFAULT 5,
    expires_at      TIMESTAMPTZ  NOT NULL,
    verified_at     TIMESTAMPTZ,
    created_at      TIMESTAMPTZ  NOT NULL
);
CREATE INDEX ix_patient_link_challenge_user ON patient_link_challenges (user_account_id, created_at DESC);
