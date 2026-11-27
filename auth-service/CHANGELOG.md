# Changelog

## 2026-11-11 — OTP and password login only

- Login methods are now OTP and identifier + password (username, verified email or verified mobile).
- Removed face login, face liveness and face reset; passkeys / device biometrics; allowed networks, registered devices and access policies; the QR / setup-link first-login hand-off.
- Staff/admin first login: OTP verification returns `nextStep=SET_PASSWORD` and a one-time `setupToken`; `POST /api/v1/auth/first-login/setup` takes `{setupToken, password, confirmPassword}`.
- OTP challenges, action tokens, consumer registration and refresh tokens are no longer bound to the requesting device.
- `UserResponse` no longer has `faceLoginEnabled`; `SecurityMaintenanceResponse` only reports password expiry.
- Prime Super Administrator: the startup "legacy bootstrap" reset was removed, so a configured administrator is never moved back to first-login setup.
- Production profile check no longer requires a biometric key or face provider; it now refuses `MOMS_OTP_DEV_LOG_CODE=true`.
- Flyway `V20__remove_face_passkey_and_device_trust.sql`.

# OTP template-variable correction

- Sends the account display name with authenticated OTP requests.
- Derives and supplies `firstName` to Notification Service templates.
- Prevents `MISSING_TEMPLATE_VARIABLES: firstName` for first-login email OTP delivery.

# Auth Service Update Summary

## Account lifecycle

- Public self-registration is available only for `HEALTHCARE_USER_CONSUMER`.
- Staff identities are created only through protected hospital-administration APIs.
- Consumer registration requires OTP verification and terms/privacy consent.
- New consumer and staff accounts enter `FIRST_LOGIN_SETUP_REQUIRED`.
- First login requires OTP, password setup, biometric consent, liveness confirmation and face enrollment.
- Active accounts support password, OTP and face login.

## Security

- Consumers may start authentication from any network or device.
- Staff requires an approved hospital network or approved/attested device.
- Raw device identifiers, OTPs, action tokens and refresh tokens are hashed.
- Face templates are encrypted using AES-GCM.
- Authentication challenges and sessions support device binding.
- Refresh-token rotation and reuse detection are enabled.
- Failed authentication state is persisted for rate limiting and lockout.
- Hospital staff creation is organization/hospital scoped.
- RFC Problem Details are returned for validation, authentication, authorization and unexpected errors.

## Database

- Flyway V5 adds consumer-registration, password, password-history, one-time action-token and consent tables.
- Previous V1-V4 migrations remain unchanged to preserve Flyway checksums.

## 2026-08-06 - Profile image and device-session update

- Added authenticated profile image upload, download, replacement, and removal.
- Added configurable local-disk image storage with a Windows development default.
- Added `profileImageUrl` and `profileImageUpdatedAt` to user responses.
- Kept healthcare-consumer registration image-free.
- Added stable app-installation header support.
- Replaced only the previous active same-device session during a new login.
- Ensured tokens are issued only after the new ACTIVE session is flushed.
- Added session ID and device installation ID to token responses.
