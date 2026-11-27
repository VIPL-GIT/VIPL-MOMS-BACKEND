-- Repeatable (re-runs only if this file changes) so it never collides with a service's own version numbers.
-- One row per permanently deleted master record. The reconciler re-asks the services that could hold a reference
-- for a while after the delete and records any late reference (a delayed consumer or an in-flight write) so it is
-- surfaced in the logs instead of silently becoming an orphan.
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
