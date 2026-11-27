CREATE TABLE tenants (
 id UUID PRIMARY KEY, tenant_code VARCHAR(50) NOT NULL UNIQUE, tenant_name VARCHAR(200) NOT NULL,
 legal_name VARCHAR(250) NOT NULL, registration_number VARCHAR(100), tax_number VARCHAR(100),
 email VARCHAR(200), mobile VARCHAR(30), website VARCHAR(300), logo_url VARCHAR(1000),
 timezone VARCHAR(80) NOT NULL, currency VARCHAR(10) NOT NULL, status VARCHAR(40) NOT NULL,
 activated_at TIMESTAMPTZ, suspended_at TIMESTAMPTZ, terminated_at TIMESTAMPTZ,
 archived_at TIMESTAMPTZ, deleted BOOLEAN NOT NULL DEFAULT FALSE,
 created_at TIMESTAMPTZ NOT NULL, updated_at TIMESTAMPTZ NOT NULL,
 created_by UUID, updated_by UUID, version BIGINT NOT NULL DEFAULT 0
);
CREATE INDEX idx_tenant_status ON tenants(status);
CREATE INDEX idx_tenant_name ON tenants(tenant_name);

CREATE TABLE tenant_addresses (
 id UUID PRIMARY KEY, tenant_id UUID NOT NULL REFERENCES tenants(id), address_type VARCHAR(30) NOT NULL,
 address_line1 VARCHAR(250) NOT NULL, address_line2 VARCHAR(250), city VARCHAR(100) NOT NULL,
 district VARCHAR(100), state VARCHAR(100) NOT NULL, country VARCHAR(100) NOT NULL,
 postal_code VARCHAR(20) NOT NULL, primary_address BOOLEAN NOT NULL DEFAULT FALSE,
 active BOOLEAN NOT NULL DEFAULT TRUE, created_at TIMESTAMPTZ NOT NULL, updated_at TIMESTAMPTZ NOT NULL,
 created_by UUID, updated_by UUID, version BIGINT NOT NULL DEFAULT 0
);
CREATE INDEX idx_tenant_address_tenant ON tenant_addresses(tenant_id);

CREATE TABLE tenant_contacts (
 id UUID PRIMARY KEY, tenant_id UUID NOT NULL REFERENCES tenants(id), contact_type VARCHAR(30) NOT NULL,
 contact_name VARCHAR(150) NOT NULL, designation VARCHAR(120), email VARCHAR(200), mobile VARCHAR(30),
 alternate_mobile VARCHAR(30), primary_contact BOOLEAN NOT NULL DEFAULT FALSE,
 active BOOLEAN NOT NULL DEFAULT TRUE, created_at TIMESTAMPTZ NOT NULL, updated_at TIMESTAMPTZ NOT NULL,
 created_by UUID, updated_by UUID, version BIGINT NOT NULL DEFAULT 0
);
CREATE INDEX idx_tenant_contact_tenant ON tenant_contacts(tenant_id);

CREATE TABLE tenant_configurations (
 id UUID PRIMARY KEY, tenant_id UUID NOT NULL REFERENCES tenants(id), config_key VARCHAR(150) NOT NULL,
 config_value TEXT NOT NULL, value_type VARCHAR(30) NOT NULL, description VARCHAR(500),
 encrypted BOOLEAN NOT NULL DEFAULT FALSE, created_at TIMESTAMPTZ NOT NULL,
 updated_at TIMESTAMPTZ NOT NULL, created_by UUID, updated_by UUID, version BIGINT NOT NULL DEFAULT 0,
 CONSTRAINT uk_tenant_config_key UNIQUE(tenant_id,config_key)
);

CREATE TABLE tenant_branding (
 id UUID PRIMARY KEY, tenant_id UUID NOT NULL UNIQUE REFERENCES tenants(id),
 application_name VARCHAR(150), logo_url VARCHAR(1000), favicon_url VARCHAR(1000),
 primary_color VARCHAR(30), secondary_color VARCHAR(30), support_email VARCHAR(200),
 support_mobile VARCHAR(30), created_at TIMESTAMPTZ NOT NULL, updated_at TIMESTAMPTZ NOT NULL,
 created_by UUID, updated_by UUID, version BIGINT NOT NULL DEFAULT 0
);

CREATE TABLE tenant_subscriptions (
 id UUID PRIMARY KEY, tenant_id UUID NOT NULL REFERENCES tenants(id), plan_code VARCHAR(80) NOT NULL,
 plan_name VARCHAR(150) NOT NULL, status VARCHAR(30) NOT NULL, starts_on DATE NOT NULL, ends_on DATE,
 maximum_hospitals INTEGER, maximum_users INTEGER, auto_renew BOOLEAN NOT NULL DEFAULT FALSE,
 notes VARCHAR(1000), created_at TIMESTAMPTZ NOT NULL, updated_at TIMESTAMPTZ NOT NULL,
 created_by UUID, updated_by UUID, version BIGINT NOT NULL DEFAULT 0
);
CREATE INDEX idx_subscription_tenant_status ON tenant_subscriptions(tenant_id,status);

CREATE TABLE tenant_status_history (
 id UUID PRIMARY KEY, tenant_id UUID NOT NULL REFERENCES tenants(id), from_status VARCHAR(40),
 to_status VARCHAR(40) NOT NULL, reason VARCHAR(500) NOT NULL, changed_by UUID NOT NULL,
 created_at TIMESTAMPTZ NOT NULL, updated_at TIMESTAMPTZ NOT NULL,
 created_by UUID, updated_by UUID, version BIGINT NOT NULL DEFAULT 0
);
CREATE INDEX idx_tenant_status_history ON tenant_status_history(tenant_id,created_at);

CREATE TABLE tenant_audit_logs (
 id UUID PRIMARY KEY, tenant_id UUID NOT NULL, actor_id UUID NOT NULL, action VARCHAR(100) NOT NULL,
 entity_type VARCHAR(100) NOT NULL, entity_id UUID, description VARCHAR(1000),
 correlation_id VARCHAR(100), created_at TIMESTAMPTZ NOT NULL, updated_at TIMESTAMPTZ NOT NULL,
 created_by UUID, updated_by UUID, version BIGINT NOT NULL DEFAULT 0
);
CREATE INDEX idx_tenant_audit ON tenant_audit_logs(tenant_id,created_at);
