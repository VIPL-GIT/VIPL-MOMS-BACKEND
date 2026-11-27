-- Same table as moms-common-lib db/platform/R__moms_platform_deletion_tombstones.sql (department-service
-- does not load the platform migrations). Written by a permanent delete, read by the deletion reconciler.
CREATE TABLE IF NOT EXISTS deletion_tombstones (
    id                UUID PRIMARY KEY,
    entity_type       VARCHAR(80)   NOT NULL,
    entity_id         UUID          NOT NULL,
    tenant_id         UUID,
    hospital_id       UUID,
    holders           VARCHAR(2000) NOT NULL,
    deleted_at        TIMESTAMPTZ   NOT NULL,
    deleted_by        UUID,
    checks_done       INTEGER       NOT NULL DEFAULT 0,
    next_check_at     TIMESTAMPTZ   NOT NULL,
    reconciled_at     TIMESTAMPTZ,
    late_references   VARCHAR(2000),
    CONSTRAINT uk_deletion_tombstone UNIQUE (entity_type, entity_id)
);
CREATE INDEX IF NOT EXISTS idx_deletion_tombstone_due ON deletion_tombstones (next_check_at) WHERE reconciled_at IS NULL;
