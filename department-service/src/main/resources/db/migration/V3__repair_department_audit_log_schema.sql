-- Repair migration for development databases where the department domain
-- migration history exists but department_audit_logs is missing or incomplete.
--
-- Do not modify already-applied V2 migrations in deployed environments.
-- This forward-only migration makes the audit table match DepartmentAuditLog.

CREATE TABLE IF NOT EXISTS department_audit_logs (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    department_id UUID NOT NULL,
    actor_id UUID NOT NULL,
    action VARCHAR(100) NOT NULL,
    entity_type VARCHAR(100) NOT NULL,
    entity_id UUID,
    description VARCHAR(1000),
    correlation_id VARCHAR(100),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0
);

-- Repair an older/incomplete audit table safely if one already exists.
ALTER TABLE department_audit_logs ADD COLUMN IF NOT EXISTS tenant_id UUID;
ALTER TABLE department_audit_logs ADD COLUMN IF NOT EXISTS hospital_id UUID;
ALTER TABLE department_audit_logs ADD COLUMN IF NOT EXISTS department_id UUID;
ALTER TABLE department_audit_logs ADD COLUMN IF NOT EXISTS actor_id UUID;
ALTER TABLE department_audit_logs ADD COLUMN IF NOT EXISTS action VARCHAR(100);
ALTER TABLE department_audit_logs ADD COLUMN IF NOT EXISTS entity_type VARCHAR(100);
ALTER TABLE department_audit_logs ADD COLUMN IF NOT EXISTS entity_id UUID;
ALTER TABLE department_audit_logs ADD COLUMN IF NOT EXISTS description VARCHAR(1000);
ALTER TABLE department_audit_logs ADD COLUMN IF NOT EXISTS correlation_id VARCHAR(100);
ALTER TABLE department_audit_logs ADD COLUMN IF NOT EXISTS created_at TIMESTAMPTZ;
ALTER TABLE department_audit_logs ADD COLUMN IF NOT EXISTS updated_at TIMESTAMPTZ;
ALTER TABLE department_audit_logs ADD COLUMN IF NOT EXISTS created_by UUID;
ALTER TABLE department_audit_logs ADD COLUMN IF NOT EXISTS updated_by UUID;
ALTER TABLE department_audit_logs ADD COLUMN IF NOT EXISTS version BIGINT DEFAULT 0;

-- Backfill only technical columns that have safe deterministic defaults.
UPDATE department_audit_logs
SET version = 0
WHERE version IS NULL;

CREATE INDEX IF NOT EXISTS idx_department_audit
    ON department_audit_logs(department_id, created_at);
