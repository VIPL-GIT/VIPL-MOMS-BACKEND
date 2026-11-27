# Auth Service contract for Staff web/mobile access

Administration Service owns staff employment, hospital/department assignments and
the desired application access policy. Auth Service remains the source of truth for
credentials, OTP, passwords, passkeys, sessions, refresh tokens and JWT issuance.

## Internal authentication

All Administration -> Auth calls send:

`X-Internal-Service-Token: <AUTH_SERVICE_INTERNAL_TOKEN>`

Auth Service validates the same value from
`AUTH_ADMINISTRATION_INTERNAL_TOKEN`.

These endpoints are internal service-to-service endpoints and are not public
Doctor/Nurse/staff registration.

## Provision / synchronize

`POST /api/v1/admin/staff-access/provision`

```json
{
  "staffId": "uuid",
  "personId": "uuid-or-null",
  "tenantId": "uuid",
  "hospitalId": "uuid-or-null",
  "departmentId": "uuid-or-null",
  "employeeCode": "DOC001",
  "displayName": "Dr Rahul Sharma",
  "workEmail": "rahul@hospital.org",
  "mobile": "9876543210",
  "webAccessEnabled": true,
  "mobileAccessEnabled": true,
  "roles": ["DOCTOR"],
  "authorities": [
    "appointment.read",
    "appointment.create",
    "appointment.update",
    "treatment.read",
    "treatment.create",
    "treatment.update",
    "records.read"
  ],
  "sendInvitation": true,
  "invitationChannel": "EMAIL_AND_SMS"
}
```

Auth Service creates or updates the account idempotently by `staffId`, binds
tenant/hospital/department scope, synchronizes staff roles and per-user module
authorities, and revokes active sessions whenever privileges, scope or an enabled
access channel are reduced.

Expected response:

```json
{
  "authUserId": "uuid",
  "status": "PENDING_ACTIVATION",
  "destinationMasked": "r***@hospital.org / ******3210"
}
```

`PENDING_ACTIVATION` is intentional. The staff member opens the Swastya portal/app,
requests the existing staff activation OTP, verifies it, and then completes the
Auth Service first-login setup policy. The administrator never creates or receives
the user's password.

## Suspend

`POST /api/v1/admin/staff-access/suspend`

```json
{
  "staffId": "uuid",
  "authUserId": "uuid"
}
```

Auth Service changes the account to `SUSPENDED` and revokes active sessions and
refresh tokens.

## Revoke

`POST /api/v1/admin/staff-access/revoke`

```json
{
  "staffId": "uuid",
  "authUserId": "uuid"
}
```

Auth Service changes the account to `DISABLED`, disables both application-channel
flags and revokes active sessions and refresh tokens.

## JWT authorization context

After activation/login, staff JWTs contain authorization context only:
`staffId`, `personId`, `organizationId`, `hospitalId`, `departmentId`, `roles`,
`authorities`, `webAccessEnabled`, `mobileAccessEnabled`, plus normal session claims.

Sensitive employment documents, passwords, OTP values, passkey private material,
biometric templates, patient data and clinical data are not copied into the JWT.
