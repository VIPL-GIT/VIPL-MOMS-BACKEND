# MOMS Auth Service — Verified Contacts and Prime Super Administrator

Java 17 / Spring Boot 4 module for healthcare-consumer registration, staff identity provisioning, OTP and password authentication, RBAC, sessions, verified contacts and the one global prime super administrator.

**Login methods (only two):**

1. **OTP**: `POST /api/v1/auth/otp/request` then `POST /api/v1/auth/otp/verify`.
2. **Identifier + password**: `POST /api/v1/auth/password/login` where the identifier is a username, a verified email or a verified mobile number.

Face login, passkeys/device biometrics and trusted network/device rules were removed in V20 (see `db/migration/V20__remove_face_passkey_and_device_trust.sql`).

## Registration rules

1. A healthcare consumer starts registration with **EMAIL or SMS** and verifies the OTP.
2. The verified contact is retained from the registration challenge. It is not required again in the completion request.
3. The completion request must contain only the alternate contact:
   - SMS verified: mobile is taken automatically; email is required and starts as `emailVerified=false`.
   - EMAIL verified: email is taken automatically; mobile is required and starts as `mobileVerified=false`.
4. The alternate contact is verified later using the authenticated profile endpoints.

## Authentication rules

- Direct email login/OTP/password/password-reset is allowed only when `emailVerified=true`.
- Direct mobile login/OTP/password/password-reset is allowed only when `mobileVerified=true`.
- Username login is always permitted as an identifier. For OTP delivery:
  1. verified mobile is selected first;
  2. otherwise verified email is selected;
  3. if neither is verified, the request returns `CONTACT_NOT_VERIFIED`.
- A username request may explicitly choose EMAIL or SMS only when that contact is verified.
- Staff first activation is the controlled exception: an admin-created staff contact may receive the first activation OTP before it becomes verified.

## Alternate contact verification

```http
POST /api/v1/profile/contact-verifications/request
Authorization: Bearer <access-token>
Content-Type: application/json

{"channel":"EMAIL"}
```

```http
POST /api/v1/profile/contact-verifications/verify
Authorization: Bearer <access-token>
Content-Type: application/json

{"challengeId":"<uuid>","otp":"123456"}
```

After successful verification, the matching flag and timestamp are updated. Access JWTs include `emailVerified`, `mobileVerified`, and `primeSuperAdmin` claims.

## Prime super administrator

Flyway migration `V7__enforce_single_prime_super_admin.sql` adds a database-level partial unique index so only one prime administrator can exist. At startup, the service checks the database. When no prime administrator exists, it creates one from environment variables and assigns the `PLATFORM_ADMIN` role.

Required on the first startup of a fresh Auth database:

```powershell
$env:PRIME_SUPER_ADMIN_ENABLED="true"
$env:PRIME_SUPER_ADMIN_USERNAME="prime.admin"
$env:PRIME_SUPER_ADMIN_DISPLAY_NAME="MOMS Prime Administrator"
$env:PRIME_SUPER_ADMIN_EMAIL="prime.admin@moms.local"
$env:PRIME_SUPER_ADMIN_MOBILE="+919876543210"
$env:PRIME_SUPER_ADMIN_EMAIL_VERIFIED="true"
$env:PRIME_SUPER_ADMIN_MOBILE_VERIFIED="true"
```

Optional UUID values:

```powershell
$env:PRIME_SUPER_ADMIN_PERSON_ID=""
$env:PRIME_SUPER_ADMIN_ORGANIZATION_ID=""
$env:PRIME_SUPER_ADMIN_PRIMARY_HOSPITAL_ID=""
```

No permanent Prime Admin password is created from the environment. The account is seeded as `FIRST_LOGIN_SETUP_REQUIRED`, receives an OTP through a verified email or mobile, and then sets its permanent password through `/api/v1/auth/first-login/setup`.

For backward compatibility, `PRIME_SUPER_ADMIN_PASSWORD` may still exist in an older startup script, but this release ignores it. An existing Prime Admin is never modified at startup.

## Notification Service integration

Auth Service generates and verifies OTPs. Notification Service renders and sends them. Both services must use the exact same JWT secret. Notification Service additionally validates issuer `moms-auth-service` and audience `notification-service`.

```powershell
$env:MOMS_JWT_SECRET="MOMS-Local-Shared-JWT-Secret-Key-2026-At-Least-32-Bytes"
$env:NOTIFICATION_SERVICE_ENABLED="true"
$env:NOTIFICATION_SERVICE_URL="http://localhost:8098"
$env:NOTIFICATION_SERVICE_AUDIENCE="notification-service"
```

## Run

```powershell
mvn clean test -pl services/auth-service -am
mvn spring-boot:run -pl services/auth-service -am "-Dspring-boot.run.profiles=local"
```


## Security administration and session release

This release adds persisted session validation, own/admin session management, concurrent-login limits, two-stage self contact changes, administrator-assisted new-contact OTP recovery, prime-admin emergency override, password change, hospital-scoped user operations, and immutable contact verification history. Normal users must verify both old and new contacts; hospital/prime assisted changes require new-contact OTP, except the explicit prime emergency override.


## First login (staff and administrators)

The client always starts OTP login through `POST /api/v1/auth/otp/request`. The Auth Service checks `first_login_setup_required` and `account_status` in the database. When setup is required it creates a `FIRST_LOGIN_SETUP` or `STAFF_ACTIVATION` OTP challenge and returns `firstLoginSetupRequired=true` with `nextStep=VERIFY_OTP_THEN_SET_PASSWORD`.

`POST /api/v1/auth/otp/verify` then returns `nextStep=SET_PASSWORD` and a short-lived one-time `setupToken` (default 10 minutes, `MOMS_FIRST_LOGIN_SETUP_TOKEN_MINUTES`). The same screen posts it to:

```http
POST /api/v1/auth/first-login/setup
Content-Type: application/json

{"setupToken":"<token>","password":"<new password>","confirmPassword":"<new password>"}
```

The password policy (minimum length, history) is enforced; a rejected password does not consume the token. On success the account becomes `ACTIVE`, password login is enabled and the response contains the session tokens. The Prime Super Administrator follows exactly the same flow.

Healthcare consumers never use this flow: registration already sets their password.
