# MOMS Auth Postman Tests — Verified Contacts and Prime Admin

## Start services

Use the same JWT secret in both terminals. On the first Auth Service startup, provide all prime-admin environment values.

```powershell
$env:MOMS_JWT_SECRET="MOMS-Local-Shared-JWT-Secret-Key-2026-At-Least-32-Bytes"
$env:PRIME_SUPER_ADMIN_ENABLED="true"
$env:PRIME_SUPER_ADMIN_USERNAME="prime.admin"
$env:PRIME_SUPER_ADMIN_DISPLAY_NAME="MOMS Prime Administrator"
$env:PRIME_SUPER_ADMIN_EMAIL="prime.admin@moms.local"
$env:PRIME_SUPER_ADMIN_MOBILE="+919876543210"
$env:NOTIFICATION_SERVICE_URL="http://localhost:8098"
```

## Import

1. Import `MOMS_Auth_HealthcareConsumer_Staff_Full.postman_collection.json`.
2. Import `MOMS_Auth_Local_HealthcareConsumer_Staff.postman_environment.json`.
3. Select the environment.
4. Keep Notification Service in mock mode or configure real providers.
5. Enter OTP values in the environment after reading them from your configured provider or controlled local debug output.

## Main assertions

- The database-created Prime Super Administrator first receives an automatic `FIRST_LOGIN_SETUP` OTP, then sets its password, and only after that can sign in normally by username, verified email or verified mobile.
- SMS registration automatically keeps the verified mobile and requires only an alternate email.
- EMAIL registration automatically keeps the verified email and requires only an alternate mobile.
- The alternate contact is unverified until the profile contact-verification flow succeeds.
- An unverified direct email/mobile identifier returns `CONTACT_NOT_VERIFIED`.
- Username OTP uses verified mobile first, then verified email.
- Generic login OTP verification cannot consume registration, password-reset or contact-verification challenges.


## Prime Admin Postman order

1. Set `primeAdminOtp` after requesting the OTP.
2. Run **Verify Prime admin first-login OTP**; the test saves `primeAdminSetupToken`.
3. Run **Complete Prime admin password setup**; the test saves access and refresh tokens.
4. Later OTP requests must return `otpPurpose=LOGIN` rather than `FIRST_LOGIN_SETUP`.
5. Keep the same `primeAdminDeviceIdentifier` for request, verification and setup. Network/device allow-list restrictions are bypassed for Prime Admin, but the device identifier is still recorded for session binding and auditing.
