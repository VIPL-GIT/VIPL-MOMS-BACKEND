-- Phase 16: central file & media storage. File bytes live on disk under the storage root (outside the application);
-- these tables hold only metadata, the upload rules and their history. No file content is stored in PostgreSQL.

CREATE TABLE file_objects (
    id                 UUID PRIMARY KEY,
    tenant_id          UUID         NOT NULL,
    hospital_id        UUID,
    category           VARCHAR(40)  NOT NULL,
    owner_type         VARCHAR(40)  NOT NULL,
    owner_id           UUID         NOT NULL,
    storage_provider   VARCHAR(20)  NOT NULL DEFAULT 'LOCAL',
    storage_key        VARCHAR(500) NOT NULL,
    stored_filename    VARCHAR(120) NOT NULL,
    original_filename  VARCHAR(255),
    content_type       VARCHAR(100) NOT NULL,
    file_extension     VARCHAR(10)  NOT NULL,
    file_size_bytes    BIGINT       NOT NULL,
    checksum_sha256    VARCHAR(64)  NOT NULL,
    image_width        INTEGER,
    image_height       INTEGER,
    thumbnail_key      VARCHAR(500),
    status             VARCHAR(20)  NOT NULL,
    confidential       BOOLEAN      NOT NULL DEFAULT FALSE,
    attached_at        TIMESTAMPTZ,
    retired_at         TIMESTAMPTZ,
    deleted_at         TIMESTAMPTZ,
    created_by         UUID,
    created_at         TIMESTAMPTZ  NOT NULL,
    updated_at         TIMESTAMPTZ  NOT NULL,
    version            BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT uq_file_objects_storage_key UNIQUE (storage_key),
    CONSTRAINT ck_file_objects_status CHECK (status IN ('PENDING', 'ATTACHED', 'RETIRED', 'DELETED')),
    CONSTRAINT ck_file_objects_size CHECK (file_size_bytes > 0)
);
CREATE INDEX idx_file_objects_owner ON file_objects (tenant_id, owner_type, owner_id, status);
CREATE INDEX idx_file_objects_cleanup ON file_objects (status, created_at) WHERE status IN ('PENDING', 'RETIRED');
CREATE INDEX idx_file_objects_tenant_status ON file_objects (tenant_id, status);

-- Upload rules: one row for the platform, optional rows per organisation and per hospital. Lower levels may only be
-- stricter; unspecified values are inherited.
CREATE TABLE file_storage_settings (
    id          UUID PRIMARY KEY,
    scope_type  VARCHAR(20) NOT NULL,
    tenant_id   UUID,
    hospital_id UUID,
    settings    JSONB       NOT NULL,
    updated_by  UUID,
    created_at  TIMESTAMPTZ NOT NULL,
    updated_at  TIMESTAMPTZ NOT NULL,
    version     BIGINT      NOT NULL DEFAULT 0,
    CONSTRAINT ck_file_settings_scope CHECK (
        (scope_type = 'PLATFORM' AND tenant_id IS NULL AND hospital_id IS NULL)
        OR (scope_type = 'TENANT' AND tenant_id IS NOT NULL AND hospital_id IS NULL)
        OR (scope_type = 'HOSPITAL' AND tenant_id IS NOT NULL AND hospital_id IS NOT NULL))
);
CREATE UNIQUE INDEX uq_file_settings_platform ON file_storage_settings (scope_type) WHERE scope_type = 'PLATFORM';
CREATE UNIQUE INDEX uq_file_settings_tenant ON file_storage_settings (tenant_id) WHERE scope_type = 'TENANT';
CREATE UNIQUE INDEX uq_file_settings_hospital ON file_storage_settings (hospital_id) WHERE scope_type = 'HOSPITAL';

CREATE TABLE file_storage_settings_history (
    id          UUID PRIMARY KEY,
    scope_type  VARCHAR(20) NOT NULL,
    tenant_id   UUID,
    hospital_id UUID,
    old_settings JSONB,
    new_settings JSONB,
    changed_by  UUID,
    changed_at  TIMESTAMPTZ NOT NULL
);
CREATE INDEX idx_file_settings_history_scope ON file_storage_settings_history (scope_type, tenant_id, hospital_id, changed_at DESC);

-- Refused or failed uploads, for the storage health panel (no file content, no personal data).
CREATE TABLE file_upload_failures (
    id          UUID PRIMARY KEY,
    tenant_id   UUID,
    hospital_id UUID,
    category    VARCHAR(40),
    reason_code VARCHAR(60) NOT NULL,
    created_at  TIMESTAMPTZ NOT NULL
);
CREATE INDEX idx_file_upload_failures_time ON file_upload_failures (created_at DESC);
