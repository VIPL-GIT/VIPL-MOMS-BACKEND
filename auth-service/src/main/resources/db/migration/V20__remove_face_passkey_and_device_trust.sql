-- V20: Login is reduced to two methods: OTP, and identifier (username / email / mobile) + password.
--
-- Removed features and their storage:
--   * Face login and face liveness   -> auth_face_attempts, auth_face_challenges,
--                                       auth_face_liveness_challenges, auth_biometric_enrollments
--   * Passkeys / device biometrics   -> auth_passkey_challenges, auth_passkey_credentials
--   * Trusted network / device rules -> auth_user_access_policies, auth_registered_devices,
--                                       auth_allowed_networks
--
-- Biometric templates are personal data; dropping these tables deletes them permanently.
-- Login history, security events, sessions and consent records are kept for audit.
-- Historical enum values (FACE, PASSKEY, ...) stay valid in the Java enums so old rows still load.

-- Child tables first (foreign keys).
DROP TABLE IF EXISTS auth_face_attempts;
DROP TABLE IF EXISTS auth_face_challenges;
DROP TABLE IF EXISTS auth_face_liveness_challenges;
DROP TABLE IF EXISTS auth_biometric_enrollments;
DROP TABLE IF EXISTS auth_passkey_challenges;
DROP TABLE IF EXISTS auth_passkey_credentials;
DROP TABLE IF EXISTS auth_user_access_policies;
DROP TABLE IF EXISTS auth_registered_devices;
DROP TABLE IF EXISTS auth_allowed_networks;

DROP INDEX IF EXISTS idx_auth_user_face_reset_required;
ALTER TABLE auth_user_accounts
    DROP COLUMN IF EXISTS face_login_enabled,
    DROP COLUMN IF EXISTS face_reset_required,
    DROP COLUMN IF EXISTS face_reset_required_since;

-- Permissions that only governed the removed features.
DELETE FROM auth_staff_authority_grants
WHERE authority_code IN (
    'auth.face.enroll', 'auth.face.view', 'auth.face.revoke',
    'auth.network.read', 'auth.network.create', 'auth.network.update',
    'auth.device.read', 'auth.device.register', 'auth.device.update',
    'auth.access-policy.read', 'auth.access-policy.update');

DELETE FROM auth_role_permissions
WHERE permission_id IN (
    SELECT id FROM auth_permissions
    WHERE code IN (
        'auth.face.enroll', 'auth.face.view', 'auth.face.revoke',
        'auth.network.read', 'auth.network.create', 'auth.network.update',
        'auth.device.read', 'auth.device.register', 'auth.device.update',
        'auth.access-policy.read', 'auth.access-policy.update'));

DELETE FROM auth_permissions
WHERE code IN (
    'auth.face.enroll', 'auth.face.view', 'auth.face.revoke',
    'auth.network.read', 'auth.network.create', 'auth.network.update',
    'auth.device.read', 'auth.device.register', 'auth.device.update',
    'auth.access-policy.read', 'auth.access-policy.update');
