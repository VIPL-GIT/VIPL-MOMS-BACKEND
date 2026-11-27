-- MOMS platform tables shared by every business service (one copy per service database).
-- Delivered from moms-common-lib via spring.flyway.locations=classpath:db/migration,classpath:db/platform

CREATE TABLE IF NOT EXISTS outbox_events (
    id                  UUID PRIMARY KEY,
    event_type          VARCHAR(100)  NOT NULL,
    aggregate_type      VARCHAR(100)  NOT NULL,
    aggregate_id        UUID,
    destination_service VARCHAR(100)  NOT NULL,
    destination_path    VARCHAR(300)  NOT NULL,
    tenant_id           UUID,
    hospital_id         UUID,
    idempotency_key     VARCHAR(200)  NOT NULL,
    payload             JSONB         NOT NULL,
    status              VARCHAR(20)   NOT NULL,
    attempts            INTEGER       NOT NULL DEFAULT 0,
    next_attempt_at     TIMESTAMPTZ   NOT NULL,
    last_error          VARCHAR(1000),
    created_at          TIMESTAMPTZ   NOT NULL,
    published_at        TIMESTAMPTZ,
    CONSTRAINT uk_outbox_idempotency UNIQUE (idempotency_key),
    CONSTRAINT ck_outbox_status CHECK (status IN ('PENDING', 'IN_FLIGHT', 'PUBLISHED', 'DEAD'))
);
CREATE INDEX IF NOT EXISTS idx_outbox_pending ON outbox_events (next_attempt_at) WHERE status IN ('PENDING', 'IN_FLIGHT');

CREATE TABLE IF NOT EXISTS processed_messages (
    idempotency_key VARCHAR(200) NOT NULL,
    consumer        VARCHAR(100) NOT NULL,
    processed_at    TIMESTAMPTZ  NOT NULL,
    PRIMARY KEY (idempotency_key, consumer)
);

CREATE TABLE IF NOT EXISTS document_sequences (
    tenant_id   UUID        NOT NULL,
    hospital_id UUID        NOT NULL,
    prefix      VARCHAR(20) NOT NULL,
    period_year INTEGER     NOT NULL,
    last_value  BIGINT      NOT NULL,
    PRIMARY KEY (tenant_id, hospital_id, prefix, period_year)
);
