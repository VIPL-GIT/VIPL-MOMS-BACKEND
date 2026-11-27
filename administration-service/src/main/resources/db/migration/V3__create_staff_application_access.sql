CREATE TABLE IF NOT EXISTS staff_application_access (
    id UUID PRIMARY KEY,
    staff_id UUID NOT NULL UNIQUE REFERENCES staff(id),
    auth_user_id UUID,
    web_access_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    mobile_access_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    access_status VARCHAR(40) NOT NULL DEFAULT 'NOT_PROVISIONED',
    invitation_channel VARCHAR(30) NOT NULL DEFAULT 'NONE',
    invitation_destination_masked VARCHAR(220),
    last_provisioned_at TIMESTAMPTZ,
    last_access_sync_at TIMESTAMPTZ,
    last_provisioning_error VARCHAR(1000),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0
);

CREATE INDEX IF NOT EXISTS idx_staff_application_access_status
    ON staff_application_access(access_status);

CREATE INDEX IF NOT EXISTS idx_staff_application_access_auth_user
    ON staff_application_access(auth_user_id);

CREATE TABLE IF NOT EXISTS staff_access_roles (
    id UUID PRIMARY KEY,
    staff_id UUID NOT NULL REFERENCES staff(id),
    role_code VARCHAR(100) NOT NULL,
    primary_role BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uk_staff_access_role UNIQUE (staff_id, role_code)
);

CREATE INDEX IF NOT EXISTS idx_staff_access_roles_staff
    ON staff_access_roles(staff_id);

CREATE TABLE IF NOT EXISTS staff_module_permissions (
    id UUID PRIMARY KEY,
    staff_id UUID NOT NULL REFERENCES staff(id),
    module_code VARCHAR(100) NOT NULL,
    can_read BOOLEAN NOT NULL DEFAULT FALSE,
    can_create BOOLEAN NOT NULL DEFAULT FALSE,
    can_update BOOLEAN NOT NULL DEFAULT FALSE,
    can_delete BOOLEAN NOT NULL DEFAULT FALSE,
    can_approve BOOLEAN NOT NULL DEFAULT FALSE,
    can_export BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uk_staff_module_permission UNIQUE (staff_id, module_code)
);

CREATE INDEX IF NOT EXISTS idx_staff_module_permissions_staff
    ON staff_module_permissions(staff_id);
