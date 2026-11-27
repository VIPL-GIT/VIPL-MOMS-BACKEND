# tenant-service

Healthcare organizations (tenants), subscriptions and module activation for MOMS / Swastya.

- Port: `8082`
- Database: `moms_tenant` (`TENANT_DB_URL`, `TENANT_DB_USERNAME`, `TENANT_DB_PASSWORD`)
- Base API: `/api/v1/tenants/**` (routed by the API Gateway)

## Access rules

- Prime Super Admin creates tenants.
- Tenant Super Admin can read/update only the tenant identified by the JWT `organizationId`.
- Tenant termination/archive and subscription changes remain Prime-only.

## Run

Production environment variables: `MOMS_JWT_SECRET`, `TENANT_DB_URL`, `TENANT_DB_USERNAME`,
`TENANT_DB_PASSWORD`, `EUREKA_URL`.

Build and run from the MOMS parent project (or the `services` workspace) so the parent POM and
`moms-common-lib` are available.
