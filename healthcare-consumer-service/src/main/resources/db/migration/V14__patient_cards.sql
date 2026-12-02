-- Phase 25b: one main patient barcode (patient card) per patient in the organisation.
-- The barcode carries only a random code ("PC1." + 12 characters + a check character). It contains no UHID, name or
-- clinical data and is not a credential: scanning it only finds the patient, and the scanning user's own permissions
-- decide what they can open. A lost card is replaced: the old code stops working at once but stays here for audit.
CREATE TABLE patient_cards (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    patient_id UUID NOT NULL REFERENCES patients (id),
    card_code VARCHAR(32) NOT NULL,
    status VARCHAR(12) NOT NULL DEFAULT 'ACTIVE',
    issued_at TIMESTAMPTZ NOT NULL,
    issued_hospital_id UUID,
    issued_by UUID,
    issued_by_name VARCHAR(200),
    print_count INT NOT NULL DEFAULT 0,
    last_printed_at TIMESTAMPTZ,
    ended_at TIMESTAMPTZ,
    end_reason VARCHAR(500),
    CONSTRAINT ck_patient_cards_status CHECK (status IN ('ACTIVE', 'REPLACED', 'REVOKED')),
    CONSTRAINT uk_patient_cards_code UNIQUE (card_code)
);
-- One current card per patient.
CREATE UNIQUE INDEX uk_patient_cards_active ON patient_cards (patient_id) WHERE status = 'ACTIVE';
CREATE INDEX idx_patient_cards_patient ON patient_cards (tenant_id, patient_id, issued_at DESC);
