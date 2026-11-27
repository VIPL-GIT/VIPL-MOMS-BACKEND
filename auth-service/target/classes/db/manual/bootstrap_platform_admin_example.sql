-- LOCAL/INITIAL PLATFORM ADMIN BOOTSTRAP EXAMPLE
-- Run only after Flyway migrations complete. Replace contact details before use.
-- The bootstrap account must verify OTP and complete password + face setup.

BEGIN;

INSERT INTO auth_user_accounts
(id, username, normalized_username, display_name, email, normalized_email,
 mobile_number, normalized_mobile, user_type, account_status,
 otp_login_enabled, password_login_enabled, face_login_enabled,
 first_login_setup_required, email_verified, mobile_verified,
 registered_at, failed_login_count, created_at, updated_at, version)
VALUES
('30000000-0000-0000-0000-000000000001',
 'platform.admin', 'platform.admin', 'Platform Administrator',
 'admin@example.com', 'admin@example.com',
 '+919999999999', '+919999999999',
 'PLATFORM_ADMIN', 'FIRST_LOGIN_SETUP_REQUIRED',
 TRUE, FALSE, FALSE, TRUE, FALSE, FALSE,
 NOW(), 0, NOW(), NOW(), 0)
ON CONFLICT (id) DO NOTHING;

INSERT INTO auth_user_role_assignments
(id, user_account_id, role_id, effective_from, status, assigned_by,
 created_at, updated_at, version)
VALUES
('30000000-0000-0000-0000-000000000002',
 '30000000-0000-0000-0000-000000000001',
 '00000000-0000-0000-0000-000000000001',
 NOW(), 'ACTIVE',
 '30000000-0000-0000-0000-000000000001',
 NOW(), NOW(), 0)
ON CONFLICT (id) DO NOTHING;

-- Local bootstrap only. Replace ANY_NETWORK with a restricted network/device
-- policy immediately after the first administrator account is initialized.
INSERT INTO auth_user_access_policies
(id, user_account_id, access_mode, require_device_attestation,
 allow_shared_hospital_device, effective_from, status,
 created_at, updated_at, version)
VALUES
('30000000-0000-0000-0000-000000000003',
 '30000000-0000-0000-0000-000000000001',
 'ANY_NETWORK', FALSE, TRUE, NOW(), 'ACTIVE', NOW(), NOW(), 0)
ON CONFLICT (user_account_id) DO NOTHING;

COMMIT;
