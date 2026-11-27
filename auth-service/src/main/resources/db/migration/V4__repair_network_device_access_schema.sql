-- Repairs network and device access tables for databases created from an older V1 migration.
-- This migration is intentionally idempotent so it is safe when some or all objects already exist.

CREATE TABLE IF NOT EXISTS auth_allowed_networks (
    id UUID PRIMARY KEY,
    organization_id UUID,
    hospital_id UUID,
    name VARCHAR(150) NOT NULL,
    cidr VARCHAR(64) NOT NULL,
    status VARCHAR(20) NOT NULL,
    valid_from TIMESTAMPTZ,
    valid_until TIMESTAMPTZ,
    description VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0
);

CREATE INDEX IF NOT EXISTS idx_auth_allowed_network_scope_status
    ON auth_allowed_networks (organization_id, hospital_id, status);

CREATE INDEX IF NOT EXISTS idx_auth_allowed_network_validity
    ON auth_allowed_networks (status, valid_from, valid_until);


CREATE TABLE IF NOT EXISTS auth_registered_devices (
    id UUID PRIMARY KEY,
    user_account_id UUID,
    organization_id UUID,
    hospital_id UUID,
    name VARCHAR(150) NOT NULL,
    identifier_type VARCHAR(40) NOT NULL,
    identifier_hash VARCHAR(128) NOT NULL,
    ownership VARCHAR(30) NOT NULL,
    status VARCHAR(20) NOT NULL,
    attestation_status VARCHAR(20) NOT NULL,
    shared_public_use BOOLEAN NOT NULL DEFAULT FALSE,
    valid_until TIMESTAMPTZ,
    last_seen_at TIMESTAMPTZ,
    last_ip_address VARCHAR(64),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0
);

CREATE UNIQUE INDEX IF NOT EXISTS uk_auth_registered_device_identifier_hash
    ON auth_registered_devices (identifier_hash);

CREATE INDEX IF NOT EXISTS idx_auth_registered_device_scope_status
    ON auth_registered_devices (organization_id, hospital_id, status);

CREATE INDEX IF NOT EXISTS idx_auth_registered_device_user
    ON auth_registered_devices (user_account_id);

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1
        FROM pg_constraint
        WHERE conname = 'fk_auth_registered_device_user'
          AND conrelid = 'auth_registered_devices'::regclass
    ) THEN
        ALTER TABLE auth_registered_devices
            ADD CONSTRAINT fk_auth_registered_device_user
            FOREIGN KEY (user_account_id)
            REFERENCES auth_user_accounts(id);
    END IF;
END
$$;


CREATE TABLE IF NOT EXISTS auth_user_access_policies (
    id UUID PRIMARY KEY,
    user_account_id UUID NOT NULL,
    access_mode VARCHAR(60) NOT NULL,
    require_device_attestation BOOLEAN NOT NULL DEFAULT TRUE,
    allow_shared_hospital_device BOOLEAN NOT NULL DEFAULT TRUE,
    effective_from TIMESTAMPTZ,
    effective_until TIMESTAMPTZ,
    status VARCHAR(20) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0
);

CREATE UNIQUE INDEX IF NOT EXISTS uk_auth_user_access_policy_user
    ON auth_user_access_policies (user_account_id);

CREATE INDEX IF NOT EXISTS idx_auth_user_access_policy_status
    ON auth_user_access_policies (status, effective_from, effective_until);

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1
        FROM pg_constraint
        WHERE conname = 'fk_auth_user_access_policy_user'
          AND conrelid = 'auth_user_access_policies'::regclass
    ) THEN
        ALTER TABLE auth_user_access_policies
            ADD CONSTRAINT fk_auth_user_access_policy_user
            FOREIGN KEY (user_account_id)
            REFERENCES auth_user_accounts(id);
    END IF;
END
$$;
