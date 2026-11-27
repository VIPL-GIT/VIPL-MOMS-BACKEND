-- Adds healthcare-user-consumer self-registration, password credentials,
-- first-login setup tokens, password reset tokens and versioned consents.

ALTER TABLE auth_user_accounts
    ADD COLUMN IF NOT EXISTS display_name VARCHAR(200),
    ADD COLUMN IF NOT EXISTS password_login_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS first_login_setup_required BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS email_verified BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS mobile_verified BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN IF NOT EXISTS registered_at TIMESTAMPTZ;

UPDATE auth_user_accounts
SET display_name = COALESCE(display_name, username)
WHERE display_name IS NULL;

ALTER TABLE auth_user_accounts
    ALTER COLUMN display_name SET NOT NULL;

UPDATE auth_user_accounts
SET user_type = 'HEALTHCARE_USER_CONSUMER'
WHERE user_type = 'PUBLIC';

CREATE TABLE IF NOT EXISTS auth_consumer_registrations (
    id UUID PRIMARY KEY,
    channel VARCHAR(20) NOT NULL,
    identifier VARCHAR(200) NOT NULL,
    normalized_identifier VARCHAR(200) NOT NULL,
    destination_masked VARCHAR(200) NOT NULL,
    otp_hash VARCHAR(128) NOT NULL,
    issued_at TIMESTAMPTZ NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    verified_at TIMESTAMPTZ,
    attempt_count INTEGER NOT NULL DEFAULT 0,
    maximum_attempts INTEGER NOT NULL DEFAULT 5,
    registration_token_hash VARCHAR(128),
    registration_token_expires_at TIMESTAMPTZ,
    completed_at TIMESTAMPTZ,
    status VARCHAR(30) NOT NULL,
    first_name VARCHAR(100),
    middle_name VARCHAR(100),
    last_name VARCHAR(100),
    date_of_birth DATE,
    gender VARCHAR(30),
    preferred_language VARCHAR(20),
    timezone VARCHAR(60),
    resulting_user_account_id UUID,
    request_ip VARCHAR(64),
    device_hash VARCHAR(128),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT fk_consumer_registration_user
        FOREIGN KEY (resulting_user_account_id) REFERENCES auth_user_accounts(id)
);

CREATE INDEX IF NOT EXISTS idx_consumer_registration_identifier
    ON auth_consumer_registrations(normalized_identifier, status);
CREATE UNIQUE INDEX IF NOT EXISTS uk_consumer_registration_token_hash
    ON auth_consumer_registrations(registration_token_hash)
    WHERE registration_token_hash IS NOT NULL;

CREATE TABLE IF NOT EXISTS auth_password_credentials (
    id UUID PRIMARY KEY,
    user_account_id UUID NOT NULL,
    password_hash VARCHAR(200) NOT NULL,
    algorithm VARCHAR(40) NOT NULL,
    password_changed_at TIMESTAMPTZ NOT NULL,
    expires_at TIMESTAMPTZ,
    status VARCHAR(20) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uk_password_credential_user UNIQUE(user_account_id),
    CONSTRAINT fk_password_credential_user
        FOREIGN KEY(user_account_id) REFERENCES auth_user_accounts(id)
);

CREATE TABLE IF NOT EXISTS auth_password_history (
    id UUID PRIMARY KEY,
    user_account_id UUID NOT NULL,
    password_hash VARCHAR(200) NOT NULL,
    changed_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT fk_password_history_user
        FOREIGN KEY(user_account_id) REFERENCES auth_user_accounts(id)
);
CREATE INDEX IF NOT EXISTS idx_password_history_user_time
    ON auth_password_history(user_account_id, changed_at DESC);

CREATE TABLE IF NOT EXISTS auth_account_action_tokens (
    id UUID PRIMARY KEY,
    user_account_id UUID NOT NULL,
    purpose VARCHAR(30) NOT NULL,
    token_hash VARCHAR(128) NOT NULL UNIQUE,
    issued_at TIMESTAMPTZ NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    consumed_at TIMESTAMPTZ,
    status VARCHAR(20) NOT NULL,
    request_ip VARCHAR(64),
    device_hash VARCHAR(128),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT fk_action_token_user
        FOREIGN KEY(user_account_id) REFERENCES auth_user_accounts(id)
);
CREATE INDEX IF NOT EXISTS idx_action_token_user_purpose
    ON auth_account_action_tokens(user_account_id, purpose, status);

CREATE TABLE IF NOT EXISTS auth_user_consents (
    id UUID PRIMARY KEY,
    user_account_id UUID NOT NULL,
    consent_type VARCHAR(40) NOT NULL,
    consent_version VARCHAR(50) NOT NULL,
    consent_text_hash VARCHAR(128) NOT NULL,
    granted_at TIMESTAMPTZ NOT NULL,
    withdrawn_at TIMESTAMPTZ,
    status VARCHAR(20) NOT NULL,
    ip_address VARCHAR(64),
    device_hash VARCHAR(128),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT fk_user_consent_user
        FOREIGN KEY(user_account_id) REFERENCES auth_user_accounts(id)
);
CREATE INDEX IF NOT EXISTS idx_user_consent_type
    ON auth_user_consents(user_account_id, consent_type, status);

-- Preserve the original stable system-role UUID when upgrading from PUBLIC_USER.
UPDATE auth_roles
SET code = 'HEALTHCARE_USER_CONSUMER',
    name = 'Healthcare User Consumer',
    description = 'Self-registered healthcare service consumer account'
WHERE code = 'PUBLIC_USER'
  AND NOT EXISTS (
      SELECT 1 FROM auth_roles WHERE code = 'HEALTHCARE_USER_CONSUMER'
  );

INSERT INTO auth_roles
(id, code, name, description, system_defined, status, created_at, updated_at, version)
VALUES
('00000000-0000-0000-0000-000000000003',
 'HEALTHCARE_USER_CONSUMER', 'Healthcare User Consumer',
 'Self-registered healthcare service consumer account', TRUE, 'ACTIVE', NOW(), NOW(), 0)
ON CONFLICT DO NOTHING;

INSERT INTO auth_permissions
(id, code, module_code, resource_code, action_code, description, status, created_at, updated_at, version)
VALUES
('10000000-0000-0000-0000-000000000016',
 'auth.staff-user.create', 'AUTH', 'staff_user', 'create',
 'Create staff accounts through hospital administration', 'ACTIVE', NOW(), NOW(), 0)
ON CONFLICT DO NOTHING;

INSERT INTO auth_role_permissions
(id, role_id, permission_id, effect, status, created_at, updated_at, version)
SELECT
    '20000000-0000-0000-0000-000000000016'::uuid,
    role.id,
    permission.id,
    'ALLOW',
    'ACTIVE',
    NOW(), NOW(), 0
FROM auth_roles role
JOIN auth_permissions permission ON permission.code = 'auth.staff-user.create'
WHERE role.code = 'PLATFORM_ADMIN'
ON CONFLICT DO NOTHING;
