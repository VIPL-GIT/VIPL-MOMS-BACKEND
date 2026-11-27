-- Phase 21: doctor orders drive the ward nursing queue.
-- A signed inpatient medicine order with administration times produces one dose task per scheduled time. Tasks belong
-- to the patient's admission (the ward is resolved at the moment the worklist is read), never to a nurse.

-- Structured schedule on the existing prescription line (the order stays authoritative; no second prescription engine).
ALTER TABLE prescription_items
    ADD COLUMN administration_times VARCHAR(200),
    ADD COLUMN start_at TIMESTAMPTZ,
    ADD COLUMN stop_at TIMESTAMPTZ,
    ADD COLUMN prn BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN prn_instructions VARCHAR(500),
    ADD COLUMN infusion BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN infusion_rate VARCHAR(120),
    ADD COLUMN infusion_volume VARCHAR(120),
    ADD COLUMN held_at TIMESTAMPTZ,
    ADD COLUMN held_by UUID,
    ADD COLUMN hold_reason VARCHAR(500);

CREATE TABLE medication_dose_tasks (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    prescription_item_id UUID NOT NULL REFERENCES prescription_items(id),
    prescription_id UUID NOT NULL REFERENCES prescriptions(id),
    encounter_id UUID NOT NULL REFERENCES encounters(id),
    admission_id UUID NOT NULL,
    patient_id UUID NOT NULL,
    due_at TIMESTAMPTZ NOT NULL,
    status VARCHAR(20) NOT NULL,
    claimed_by UUID,
    claimed_by_name VARCHAR(200),
    claimed_at TIMESTAMPTZ,
    administration_id UUID,
    completed_by UUID,
    completed_by_name VARCHAR(200),
    completed_at TIMESTAMPTZ,
    cancelled_at TIMESTAMPTZ,
    cancel_reason VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_medication_dose_tasks_status CHECK (status IN ('SCHEDULED', 'GIVEN', 'HELD', 'REFUSED', 'MISSED', 'CANCELLED')),
    -- One task per scheduled time of an order: regeneration and concurrent worklist reads can never duplicate a dose.
    CONSTRAINT uq_medication_dose_tasks_item_due UNIQUE (prescription_item_id, due_at)
);
CREATE INDEX idx_medication_dose_tasks_admission_due ON medication_dose_tasks (tenant_id, hospital_id, admission_id, due_at);
CREATE INDEX idx_medication_dose_tasks_open ON medication_dose_tasks (tenant_id, hospital_id, due_at) WHERE status = 'SCHEDULED';

-- A chart entry made from a task is that task's only entry; a retried request with the same key returns the same entry.
ALTER TABLE medication_administrations
    ADD COLUMN dose_task_id UUID REFERENCES medication_dose_tasks(id),
    ADD COLUMN idempotency_key VARCHAR(80),
    ADD COLUMN identification VARCHAR(20),
    ADD CONSTRAINT ck_medication_administrations_identification CHECK (identification IS NULL OR identification IN ('SCAN', 'MANUAL'));
CREATE UNIQUE INDEX uq_medication_administrations_task ON medication_administrations (dose_task_id)
    WHERE dose_task_id IS NOT NULL AND entered_in_error_at IS NULL;
CREATE UNIQUE INDEX uq_medication_administrations_idempotency ON medication_administrations (tenant_id, hospital_id, idempotency_key)
    WHERE idempotency_key IS NOT NULL;
ALTER TABLE medication_dose_tasks ADD CONSTRAINT fk_medication_dose_tasks_administration
    FOREIGN KEY (administration_id) REFERENCES medication_administrations(id);

-- IV fluids and infusions: one running infusion per order line, continued across shifts by whoever is on duty.
CREATE TABLE infusions (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    prescription_item_id UUID NOT NULL REFERENCES prescription_items(id),
    prescription_id UUID NOT NULL REFERENCES prescriptions(id),
    admission_id UUID NOT NULL,
    patient_id UUID NOT NULL,
    status VARCHAR(20) NOT NULL,
    started_at TIMESTAMPTZ NOT NULL,
    started_by UUID NOT NULL,
    started_by_name VARCHAR(200),
    ended_at TIMESTAMPTZ,
    ended_by UUID,
    ended_by_name VARCHAR(200),
    end_reason VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_infusions_status CHECK (status IN ('RUNNING', 'PAUSED', 'COMPLETED', 'STOPPED'))
);
CREATE UNIQUE INDEX uq_infusions_open_per_item ON infusions (prescription_item_id) WHERE status IN ('RUNNING', 'PAUSED');
CREATE INDEX idx_infusions_admission ON infusions (tenant_id, hospital_id, admission_id, started_at DESC);

CREATE TABLE infusion_events (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    infusion_id UUID NOT NULL REFERENCES infusions(id),
    event_type VARCHAR(20) NOT NULL,
    event_at TIMESTAMPTZ NOT NULL,
    recorded_by UUID NOT NULL,
    recorded_by_name VARCHAR(200),
    rate_observed VARCHAR(120),
    volume_infused VARCHAR(120),
    site_condition VARCHAR(200),
    note VARCHAR(1000),
    idempotency_key VARCHAR(80),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_infusion_events_type CHECK (event_type IN ('STARTED', 'MONITORED', 'PAUSED', 'RESUMED', 'COMPLETED', 'STOPPED'))
);
CREATE INDEX idx_infusion_events_infusion ON infusion_events (infusion_id, event_at);
CREATE UNIQUE INDEX uq_infusion_events_idempotency ON infusion_events (tenant_id, hospital_id, idempotency_key) WHERE idempotency_key IS NOT NULL;
