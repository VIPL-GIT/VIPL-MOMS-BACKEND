-- Online payments for public appointment booking (5 Dec 2026). Provider MOCK only for now: a stand-in gateway used for
-- local development and testing — no money moves. A real provider plugs in behind the same intent lifecycle:
--   CREATED → SUCCEEDED | FAILED (a FAILED intent can be retried until it expires) → REFUNDED; CREATED → EXPIRED.
CREATE TABLE IF NOT EXISTS payment_intents (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    appointment_id UUID NOT NULL,
    patient_id UUID NOT NULL,
    user_id UUID NOT NULL,
    amount NUMERIC(12,2) NOT NULL CHECK (amount > 0),
    currency VARCHAR(3) NOT NULL,
    description VARCHAR(200),
    provider VARCHAR(30) NOT NULL,
    status VARCHAR(20) NOT NULL CHECK (status IN ('CREATED', 'SUCCEEDED', 'FAILED', 'EXPIRED', 'REFUNDED')),
    reference VARCHAR(80),
    refund_reference VARCHAR(80),
    failure_reason VARCHAR(300),
    attempts INTEGER NOT NULL DEFAULT 0,
    expires_at TIMESTAMPTZ,
    completed_at TIMESTAMPTZ,
    refunded_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    version BIGINT NOT NULL DEFAULT 0
);
-- At most one live (not failed/expired) intent per appointment: retries reuse it, so a patient is never charged twice.
CREATE UNIQUE INDEX IF NOT EXISTS uk_payment_intents_appointment_live ON payment_intents (appointment_id)
    WHERE status IN ('CREATED', 'SUCCEEDED', 'REFUNDED');
CREATE INDEX IF NOT EXISTS idx_payment_intents_scope ON payment_intents (tenant_id, hospital_id, created_at);
