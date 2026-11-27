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

CREATE INDEX IF NOT EXISTS idx_network_scope_status
    ON auth_allowed_networks (
    organization_id,
    hospital_id,
    status
    );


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

    version BIGINT NOT NULL DEFAULT 0,

    CONSTRAINT fk_registered_device_user
    FOREIGN KEY (user_account_id)
    REFERENCES auth_user_accounts(id),

    CONSTRAINT uk_registered_device_identifier_hash
    UNIQUE (identifier_hash)
    );

CREATE INDEX IF NOT EXISTS idx_device_scope_status
    ON auth_registered_devices (
    organization_id,
    hospital_id,
    status
    );

CREATE INDEX IF NOT EXISTS idx_registered_device_user
    ON auth_registered_devices (
    user_account_id
    );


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

CREATE INDEX IF NOT EXISTS idx_auth_allowed_network_scope
    ON auth_allowed_networks (
    organization_id,
    hospital_id,
    status
    );