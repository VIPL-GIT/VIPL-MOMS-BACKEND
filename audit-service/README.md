# audit-service

**Purpose:** Append-only activity, patient-access, role-change, export and compliance audit records.

- Port: `8100`
- Database: `audit_service`
- Base API: `/api/audit/v1`
- Required example permission: `audit.view`

Add domain code inside the prepared `entity`, `repository`, `service`, `dto`, `mapper`, `validation`, `specification`, and `event` packages.
