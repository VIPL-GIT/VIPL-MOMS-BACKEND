-- Authenticated profile images stored on configurable local disk.
-- Registration remains image-free; the user uploads/replaces an image later from the profile page.
ALTER TABLE auth_user_accounts
    ADD COLUMN IF NOT EXISTS profile_image_url VARCHAR(1000),
    ADD COLUMN IF NOT EXISTS profile_image_storage_key VARCHAR(500),
    ADD COLUMN IF NOT EXISTS profile_image_content_type VARCHAR(100),
    ADD COLUMN IF NOT EXISTS profile_image_updated_at TIMESTAMPTZ;

CREATE INDEX IF NOT EXISTS idx_user_profile_image_updated
    ON auth_user_accounts(profile_image_updated_at)
    WHERE profile_image_storage_key IS NOT NULL;

-- Keep only the newest ACTIVE session for an existing user/device pair before
-- enforcing the production one-active-session-per-installation constraint.
WITH ranked_sessions AS (
    SELECT id,
           ROW_NUMBER() OVER (
               PARTITION BY user_account_id, device_hash
               ORDER BY authenticated_at DESC, created_at DESC
           ) AS row_number
    FROM auth_user_sessions
    WHERE status = 'ACTIVE'
      AND device_hash IS NOT NULL
)
UPDATE auth_user_sessions AS target
SET status = 'REVOKED',
    revoked_at = COALESCE(target.revoked_at, NOW()),
    revoke_reason = COALESCE(
        target.revoke_reason,
        'Replaced during same-device session migration'
    ),
    updated_at = NOW()
FROM ranked_sessions ranked
WHERE target.id = ranked.id
  AND ranked.row_number > 1;

CREATE UNIQUE INDEX IF NOT EXISTS uq_active_session_user_device
    ON auth_user_sessions(user_account_id, device_hash)
    WHERE status = 'ACTIVE'
      AND device_hash IS NOT NULL;
