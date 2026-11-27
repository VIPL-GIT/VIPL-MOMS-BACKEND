CREATE TABLE notification_templates (
    id UUID PRIMARY KEY,
    tenant_id UUID,
    hospital_id UUID,
    code VARCHAR(100) NOT NULL,
    notification_type VARCHAR(50) NOT NULL,
    channel VARCHAR(20) NOT NULL,
    locale VARCHAR(20) NOT NULL,
    subject_template VARCHAR(500),
    body_template TEXT NOT NULL,
    content_type VARCHAR(20) NOT NULL,
    provider_template_id VARCHAR(200),
    active BOOLEAN NOT NULL DEFAULT TRUE,
    version_number INTEGER NOT NULL,
    created_by VARCHAR(150) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_notification_template_channel CHECK (channel IN ('EMAIL','SMS','WHATSAPP')),
    CONSTRAINT ck_notification_template_content_type CHECK (content_type IN ('TEXT','HTML')),
    CONSTRAINT ck_notification_template_version CHECK (version_number > 0)
);

CREATE UNIQUE INDEX ux_notification_template_version
    ON notification_templates (
        COALESCE(tenant_id, '00000000-0000-0000-0000-000000000000'::uuid),
        COALESCE(hospital_id, '00000000-0000-0000-0000-000000000000'::uuid),
        code, channel, locale, version_number
    );
CREATE INDEX ix_notification_template_resolution
    ON notification_templates (code, channel, locale, active, tenant_id, hospital_id);

CREATE TABLE notifications (
    id UUID PRIMARY KEY,
    idempotency_key VARCHAR(150) NOT NULL,
    tenant_id UUID,
    hospital_id UUID,
    external_reference VARCHAR(150),
    notification_type VARCHAR(50) NOT NULL,
    priority VARCHAR(20) NOT NULL,
    status VARCHAR(30) NOT NULL,
    scheduled_at TIMESTAMPTZ,
    requested_by VARCHAR(150) NOT NULL,
    correlation_id VARCHAR(128),
    common_variables JSONB NOT NULL DEFAULT '{}'::jsonb,
    metadata JSONB NOT NULL DEFAULT '{}'::jsonb,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_notification_priority CHECK (priority IN ('LOW','NORMAL','HIGH','CRITICAL')),
    CONSTRAINT ck_notification_status CHECK (status IN ('QUEUED','PROCESSING','PARTIALLY_SENT','SENT','FAILED','CANCELLED'))
);

CREATE UNIQUE INDEX ux_notification_idempotency
    ON notifications (COALESCE(tenant_id, '00000000-0000-0000-0000-000000000000'::uuid), idempotency_key);
CREATE INDEX ix_notification_search
    ON notifications (tenant_id, hospital_id, notification_type, status, created_at DESC);
CREATE INDEX ix_notification_external_reference ON notifications (external_reference);

CREATE TABLE notification_deliveries (
    id UUID PRIMARY KEY,
    notification_id UUID NOT NULL REFERENCES notifications(id) ON DELETE CASCADE,
    recipient_user_id UUID,
    channel VARCHAR(20) NOT NULL,
    destination VARCHAR(320) NOT NULL,
    normalized_destination VARCHAR(320) NOT NULL,
    template_id UUID REFERENCES notification_templates(id),
    locale VARCHAR(20) NOT NULL,
    subject VARCHAR(500),
    body TEXT NOT NULL,
    content_type VARCHAR(20) NOT NULL,
    provider_template_id VARCHAR(200),
    provider_name VARCHAR(100),
    provider_message_id VARCHAR(250),
    status VARCHAR(30) NOT NULL,
    attempt_count INTEGER NOT NULL DEFAULT 0,
    max_attempts INTEGER NOT NULL,
    next_attempt_at TIMESTAMPTZ,
    sent_at TIMESTAMPTZ,
    delivered_at TIMESTAMPTZ,
    read_at TIMESTAMPTZ,
    failed_at TIMESTAMPTZ,
    failure_code VARCHAR(100),
    failure_message VARCHAR(1000),
    variables JSONB NOT NULL DEFAULT '{}'::jsonb,
    metadata JSONB NOT NULL DEFAULT '{}'::jsonb,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_notification_delivery_channel CHECK (channel IN ('EMAIL','SMS','WHATSAPP')),
    CONSTRAINT ck_notification_delivery_content_type CHECK (content_type IN ('TEXT','HTML')),
    CONSTRAINT ck_notification_delivery_status CHECK (status IN ('QUEUED','PROCESSING','RETRY_SCHEDULED','SENT','DELIVERED','READ','FAILED','CANCELLED')),
    CONSTRAINT ck_notification_delivery_attempts CHECK (attempt_count >= 0 AND max_attempts > 0)
);

CREATE INDEX ix_notification_delivery_notification ON notification_deliveries (notification_id, created_at);
CREATE INDEX ix_notification_delivery_due ON notification_deliveries (status, next_attempt_at);
CREATE INDEX ix_notification_delivery_user ON notification_deliveries (recipient_user_id, created_at DESC);
CREATE UNIQUE INDEX ux_notification_delivery_provider_message
    ON notification_deliveries (provider_message_id) WHERE provider_message_id IS NOT NULL;

CREATE TABLE notification_delivery_attempts (
    id UUID PRIMARY KEY,
    delivery_id UUID NOT NULL REFERENCES notification_deliveries(id) ON DELETE CASCADE,
    attempt_number INTEGER NOT NULL,
    provider_name VARCHAR(100) NOT NULL,
    status VARCHAR(20) NOT NULL,
    started_at TIMESTAMPTZ NOT NULL,
    completed_at TIMESTAMPTZ,
    provider_message_id VARCHAR(250),
    response_code VARCHAR(100),
    error_message VARCHAR(1000),
    duration_ms BIGINT,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_notification_attempt_status CHECK (status IN ('STARTED','SUCCEEDED','FAILED')),
    CONSTRAINT ck_notification_attempt_number CHECK (attempt_number > 0)
);

CREATE UNIQUE INDEX ux_notification_delivery_attempt
    ON notification_delivery_attempts (delivery_id, attempt_number);

CREATE TABLE notification_preferences (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL,
    tenant_id UUID,
    hospital_id UUID,
    notification_type VARCHAR(50),
    channel VARCHAR(20) NOT NULL,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    quiet_hours_start TIME,
    quiet_hours_end TIME,
    timezone VARCHAR(60) NOT NULL DEFAULT 'Asia/Kolkata',
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_notification_preference_channel CHECK (channel IN ('EMAIL','SMS','WHATSAPP')),
    CONSTRAINT ck_notification_preference_quiet_hours CHECK (
        (quiet_hours_start IS NULL AND quiet_hours_end IS NULL)
        OR (quiet_hours_start IS NOT NULL AND quiet_hours_end IS NOT NULL)
    )
);

CREATE UNIQUE INDEX ux_notification_preference_scope
    ON notification_preferences (
        user_id,
        COALESCE(tenant_id, '00000000-0000-0000-0000-000000000000'::uuid),
        COALESCE(hospital_id, '00000000-0000-0000-0000-000000000000'::uuid),
        COALESCE(notification_type, '*'),
        channel
    );
CREATE INDEX ix_notification_preference_lookup
    ON notification_preferences (user_id, notification_type, channel, tenant_id, hospital_id);

CREATE TABLE notification_audit_events (
    id UUID PRIMARY KEY,
    notification_id UUID,
    delivery_id UUID,
    action VARCHAR(50) NOT NULL,
    actor VARCHAR(150) NOT NULL,
    correlation_id VARCHAR(128),
    details JSONB NOT NULL DEFAULT '{}'::jsonb,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    version BIGINT NOT NULL DEFAULT 0
);

CREATE INDEX ix_notification_audit_notification ON notification_audit_events (notification_id, created_at);
CREATE INDEX ix_notification_audit_delivery ON notification_audit_events (delivery_id, created_at);
