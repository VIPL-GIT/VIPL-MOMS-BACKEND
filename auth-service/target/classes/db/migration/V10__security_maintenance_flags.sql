-- Security maintenance state used by the mobile application after login.
ALTER TABLE auth_user_accounts
    ADD COLUMN IF NOT EXISTS face_reset_required BOOLEAN NOT NULL DEFAULT FALSE;

ALTER TABLE auth_user_accounts
    ADD COLUMN IF NOT EXISTS face_reset_required_since TIMESTAMPTZ;

CREATE INDEX IF NOT EXISTS idx_auth_user_face_reset_required
    ON auth_user_accounts (face_reset_required)
    WHERE face_reset_required = TRUE;

-- Keep existing enrollments aligned with the configured 0.72 platform threshold.
UPDATE auth_biometric_enrollments
SET minimum_match_threshold = 0.72
WHERE minimum_match_threshold > 0.72;
