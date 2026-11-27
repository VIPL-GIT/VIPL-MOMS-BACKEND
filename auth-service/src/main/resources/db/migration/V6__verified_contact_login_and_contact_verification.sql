-- Adds auditable contact-verification timestamps and binds every new OTP
-- challenge to the exact contact value used when the challenge was created.

ALTER TABLE auth_user_accounts
    ADD COLUMN IF NOT EXISTS email_verified_at TIMESTAMPTZ,
    ADD COLUMN IF NOT EXISTS mobile_verified_at TIMESTAMPTZ;

UPDATE auth_user_accounts
SET email_verified_at = COALESCE(email_verified_at, registered_at, updated_at, CURRENT_TIMESTAMP)
WHERE email_verified = TRUE
  AND email_verified_at IS NULL;

UPDATE auth_user_accounts
SET mobile_verified_at = COALESCE(mobile_verified_at, registered_at, updated_at, CURRENT_TIMESTAMP)
WHERE mobile_verified = TRUE
  AND mobile_verified_at IS NULL;

ALTER TABLE auth_otp_challenges
    ADD COLUMN IF NOT EXISTS destination_hash VARCHAR(128);

CREATE INDEX IF NOT EXISTS idx_otp_user_purpose_status
    ON auth_otp_challenges(user_account_id, purpose, status);
