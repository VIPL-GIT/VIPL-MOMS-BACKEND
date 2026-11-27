-- Phase 11: a registration submitted twice (double click, network retry, two tabs) creates one patient. The client
-- sends an Idempotency-Key per registration form; the first request records it with the patient it created and a
-- repeat with the same key answers with that patient instead of creating another record.
CREATE TABLE IF NOT EXISTS patient_registration_requests (
    tenant_id       UUID         NOT NULL,
    idempotency_key VARCHAR(100) NOT NULL,
    hospital_id     UUID         NOT NULL,
    patient_id      UUID         REFERENCES patients(id),
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    PRIMARY KEY (tenant_id, idempotency_key)
);
CREATE INDEX IF NOT EXISTS idx_patient_registration_requests_created ON patient_registration_requests (created_at);
