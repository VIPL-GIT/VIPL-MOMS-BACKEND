# department-service

Department hierarchy and operational configuration for MOMS / Swastya.

## Base API

`/api/v1/departments`

## Implemented capabilities

- Department master create/list/read/update
- Tenant and hospital scoped authorization
- Parent department hierarchy with cycle protection
- Department type and lifecycle status
- Head of Department assignment history
- Department specialties
- Healthcare service mappings
- Hospital service-location mappings
- Status history
- Audit history
- Spring Data JPA 4 non-null Specifications

Cross-service IDs (staff, healthcare service and hospital service location) are stored as references. The React portal resolves those references through real dropdown data instead of requiring administrators to type UUIDs.

## Database migrations

Hibernate runs with `ddl-auto: validate`, so Flyway must migrate first (Spring Boot 4 needs
`spring-boot-starter-flyway`). `V3__repair_department_audit_log_schema.sql` re-creates
`department_audit_logs` on older development databases that missed it; no
`baseline-on-migrate` is enabled.
