# MOMS Administration Service

Administration Service owns the staff business domain for Swastya/MOMS. It supports doctors, nurses, pharmacists, technicians, allied-health professionals, administrators and support employees without mixing security roles with employment/profession data.

## Main capabilities

- Staff master and lifecycle
- Staff type and employment type
- Multi-hospital assignments
- Multi-department assignments
- Professional registration/profile for doctors, nurses, pharmacists and allied health staff
- Qualifications and document metadata
- Emergency contacts
- Weekly shift assignments
- Leave administration
- Status history and audit trail
- Tenant and hospital scope enforcement from JWT claims

Base API: `/api/v1/administration/staff`

Flyway owns schema changes and Hibernate runs with `ddl-auto: validate`.


## Staff portal and mobile access

Staff employment and professional data remains owned by Administration Service.
Login credentials, OTP, passkeys and sessions remain owned by Auth Service.

New Administration endpoints:

- `GET /api/v1/administration/staff/access-templates`
- `GET /api/v1/administration/staff/access-templates/{staffType}`
- `GET /api/v1/administration/staff/{staffId}/access`
- `PUT /api/v1/administration/staff/{staffId}/access`
- `POST /api/v1/administration/staff/{staffId}/access/apply-template`
- `POST /api/v1/administration/staff/{staffId}/access/provision`
- `POST /api/v1/administration/staff/{staffId}/access/suspend`
- `POST /api/v1/administration/staff/{staffId}/access/revoke`

Access configuration stores:

- web / portal access
- mobile-app access
- requested role codes
- module permissions: read, create, update, delete, approve, export
- Auth user linkage and provisioning status

The Auth integration is disabled by default. When enabled, Administration Service
calls the configured internal Auth Service provisioning/suspend/revoke endpoints.
Never store passwords, OTPs, refresh tokens or passkey secrets in Administration Service.
