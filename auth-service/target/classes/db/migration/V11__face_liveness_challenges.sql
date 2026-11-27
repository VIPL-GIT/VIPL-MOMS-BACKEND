CREATE TABLE IF NOT EXISTS auth_face_liveness_challenges (
    id UUID PRIMARY KEY,
    user_account_id UUID NOT NULL REFERENCES auth_user_accounts(id),
    purpose VARCHAR(40) NOT NULL,
    nonce_hash VARCHAR(128) NOT NULL,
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
CREATE INDEX IF NOT EXISTS idx_face_liveness_user_status
    ON auth_face_liveness_challenges(user_account_id, status);
CREATE INDEX IF NOT EXISTS idx_face_liveness_expiry
    ON auth_face_liveness_challenges(expires_at);
