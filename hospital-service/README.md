# hospital-service

Hospitals (branches) and their physical facilities for MOMS / Swastya.

- Port: `8083`
- Database: `moms_hospital` (`HOSPITAL_DB_URL`, `HOSPITAL_DB_USERNAME`, `HOSPITAL_DB_PASSWORD`)
- Base API: `/api/v1/hospitals/**` (routed by the API Gateway)

## Access rules

- Prime Super Admin can create a hospital under any tenant.
- Tenant Super Admin can create/update branches only inside the JWT organization.
- Hospital Admin has `hospital.internal.manage` for its assigned JWT hospital and cannot create another branch.
- Hospital creation validates the tenant through Tenant Service using the caller's JWT.

## Domain

- Facility hierarchy: Hospital → Campus → Building → Floor → Wing → Room → Bed.
- Addresses, contacts, licences, accreditations, operating hours, service locations,
  lifecycle status history and audit records.

## Run

Production environment variables: `MOMS_JWT_SECRET`, `HOSPITAL_DB_URL`, `HOSPITAL_DB_USERNAME`,
`HOSPITAL_DB_PASSWORD`, `TENANT_SERVICE_URL`, `EUREKA_URL`.

Build and run from the MOMS parent project (or the `services` workspace) so the parent POM and
`moms-common-lib` are available.
