-- Guarantees that the entire MOMS platform has at most one global prime super administrator.
-- Startup provisioning creates that account from environment variables only when none exists.

ALTER TABLE auth_user_accounts
    ADD COLUMN IF NOT EXISTS prime_super_admin BOOLEAN NOT NULL DEFAULT FALSE;

ALTER TABLE auth_user_accounts
    DROP CONSTRAINT IF EXISTS ck_prime_super_admin_platform_type;

ALTER TABLE auth_user_accounts
    ADD CONSTRAINT ck_prime_super_admin_platform_type
    CHECK (prime_super_admin = FALSE OR user_type = 'PLATFORM_ADMIN');

CREATE UNIQUE INDEX IF NOT EXISTS ux_auth_single_prime_super_admin
    ON auth_user_accounts (prime_super_admin)
    WHERE prime_super_admin = TRUE;
