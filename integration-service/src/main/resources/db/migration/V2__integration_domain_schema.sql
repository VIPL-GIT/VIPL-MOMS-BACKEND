-- integration-service: domain schema (generated from the service domain spec; reviewed and versioned).

CREATE TABLE external_systems (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    code VARCHAR(40) NOT NULL,
    name VARCHAR(150) NOT NULL,
    system_type VARCHAR(40) NOT NULL,
    base_url VARCHAR(500) NOT NULL,
    credential_secret_name VARCHAR(150),
    notes VARCHAR(1000),
    status VARCHAR(40) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_external_systems_system_type CHECK (system_type IN ('PACS', 'LIS', 'ABDM_GATEWAY', 'SMS_PROVIDER', 'EMAIL_PROVIDER', 'PAYMENT_GATEWAY', 'TPA', 'ERP', 'OTHER')),
    CONSTRAINT ck_external_systems_status CHECK (status IN ('ACTIVE', 'INACTIVE'))
);
CREATE INDEX idx_external_systems_scope ON external_systems (tenant_id, hospital_id, status);
CREATE UNIQUE INDEX uk_external_systems_code ON external_systems (tenant_id, hospital_id, lower(code));

CREATE TABLE webhook_subscriptions (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    name VARCHAR(150) NOT NULL,
    target_url VARCHAR(500) NOT NULL,
    event_types VARCHAR(1000) NOT NULL,
    secret_ciphertext VARCHAR(500) NOT NULL,
    status VARCHAR(40) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_webhook_subscriptions_status CHECK (status IN ('ACTIVE', 'INACTIVE'))
);
CREATE INDEX idx_webhook_subscriptions_scope ON webhook_subscriptions (tenant_id, hospital_id, status);

CREATE TABLE webhook_deliveries (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    subscription_id UUID NOT NULL REFERENCES webhook_subscriptions(id),
    event_id UUID NOT NULL,
    event_type VARCHAR(100) NOT NULL,
    payload TEXT NOT NULL,
    status VARCHAR(40) NOT NULL DEFAULT 'PENDING',
    attempts INTEGER NOT NULL DEFAULT 0,
    next_attempt_at TIMESTAMPTZ NOT NULL,
    last_response_code INTEGER,
    last_error VARCHAR(1000),
    delivered_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_webhook_deliveries_status CHECK (status IN ('PENDING', 'DELIVERED', 'FAILED', 'DEAD')),
    CONSTRAINT uk_webhook_delivery_event UNIQUE (subscription_id, event_id)
);
CREATE INDEX idx_webhook_deliveries_scope ON webhook_deliveries (tenant_id, hospital_id, status);
CREATE INDEX idx_webhook_deliveries_subscription_id ON webhook_deliveries (subscription_id);
CREATE INDEX idx_webhook_deliveries_due ON webhook_deliveries (status, next_attempt_at);
