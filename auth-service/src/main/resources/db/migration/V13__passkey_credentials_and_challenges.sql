CREATE TABLE auth_passkey_credentials (
    id UUID PRIMARY KEY,
    user_account_id UUID NOT NULL REFERENCES auth_user_accounts(id),
    credential_id VARCHAR(1024) NOT NULL UNIQUE,
    public_key_spki_base64 TEXT NOT NULL,
    public_key_algorithm INTEGER NOT NULL,
    sign_count BIGINT NOT NULL DEFAULT 0,
    device_name VARCHAR(200),
    transports VARCHAR(500),
    status VARCHAR(20) NOT NULL,
    registered_at TIMESTAMPTZ NOT NULL,
    last_used_at TIMESTAMPTZ,
    revoked_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0
);

CREATE INDEX idx_passkey_user_status
    ON auth_passkey_credentials(user_account_id, status);

CREATE INDEX idx_passkey_credential_id
    ON auth_passkey_credentials(credential_id);

CREATE TABLE auth_passkey_challenges (
    id UUID PRIMARY KEY,
    user_account_id UUID NOT NULL REFERENCES auth_user_accounts(id),
    purpose VARCHAR(40) NOT NULL,
    challenge_hash VARCHAR(128) NOT NULL,
    issued_at TIMESTAMPTZ NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    completed_at TIMESTAMPTZ,
    status VARCHAR(20) NOT NULL,
    device_hash VARCHAR(128),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0
);

CREATE INDEX idx_passkey_challenge_user_status
    ON auth_passkey_challenges(user_account_id, status);
