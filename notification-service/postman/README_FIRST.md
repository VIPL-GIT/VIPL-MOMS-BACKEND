# MOMS Notification Service Postman Tests

This package tests EMAIL, SMS and WhatsApp delivery plus Auth Service OTP integration.

Use the same JWT secret and service-token contract as Auth Service:

```powershell
$env:MOMS_JWT_SECRET="MOMS-Local-Shared-JWT-Secret-Key-2026-At-Least-32-Bytes"
$env:MOMS_JWT_ISSUER="moms-auth-service"
$env:MOMS_JWT_AUDIENCE="notification-service"
$env:NOTIFICATION_MOCK_ENABLED="true"
```

Import the collection and environment. Set `serviceAccessToken` to a current Auth Service service JWT containing audience `notification-service` and authorities `notification.send` plus `notification.preference.bypass`.

The collection includes registration, login, first-login, password-reset and contact-verification OTP tests. Contact-verification tests cover both EMAIL and SMS templates.
