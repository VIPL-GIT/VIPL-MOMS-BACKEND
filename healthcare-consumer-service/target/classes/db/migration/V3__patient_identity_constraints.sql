-- ABHA number identifies one person: unique within a tenant when present.
CREATE UNIQUE INDEX uk_patients_abha ON patients (tenant_id, abha_number) WHERE abha_number IS NOT NULL;

-- At most one active primary contact per patient.
CREATE UNIQUE INDEX uk_patient_contacts_primary ON patient_contacts (patient_id)
    WHERE primary_contact = TRUE AND active = TRUE;

CREATE INDEX idx_patient_consents_patient ON patient_consents (patient_id, consent_type, status);

ALTER TABLE patient_consents
    ADD CONSTRAINT ck_patient_consents_withdrawal
    CHECK ((status <> 'WITHDRAWN') OR (withdrawn_at IS NOT NULL));
