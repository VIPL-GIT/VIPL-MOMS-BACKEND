-- Phase 21: procedure fulfilment (ECG first).
-- A procedure order (for example a 12-lead ECG) is performed, interpreted, then verified by a different clinician
-- before the doctor and the patient see the report. The order stays the authoritative request; the study records
-- the work done on it. Procedures are not routed to radiology or the laboratory.

CREATE TABLE procedure_studies (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    clinical_order_id UUID NOT NULL REFERENCES clinical_orders(id),
    encounter_id UUID NOT NULL REFERENCES encounters(id),
    admission_id UUID,
    patient_id UUID NOT NULL,
    patient_name VARCHAR(200),
    patient_uhid VARCHAR(40),
    order_number VARCHAR(30) NOT NULL,
    service_id UUID NOT NULL,
    service_code VARCHAR(40),
    service_name VARCHAR(200) NOT NULL,
    priority VARCHAR(20) NOT NULL,
    clinical_notes VARCHAR(1000),
    ordering_doctor_id UUID,
    ordering_doctor_name VARCHAR(200),
    ordered_at TIMESTAMPTZ NOT NULL,
    status VARCHAR(20) NOT NULL,
    performed_at TIMESTAMPTZ,
    performed_by UUID,
    performed_by_name VARCHAR(200),
    performed_notes VARCHAR(2000),
    findings VARCHAR(4000),
    interpretation VARCHAR(2000),
    reported_at TIMESTAMPTZ,
    reported_by UUID,
    reported_by_name VARCHAR(200),
    verified_at TIMESTAMPTZ,
    verified_by UUID,
    verified_by_name VARCHAR(200),
    cancelled_at TIMESTAMPTZ,
    cancel_reason VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uq_procedure_studies_order UNIQUE (clinical_order_id),
    CONSTRAINT ck_procedure_studies_status CHECK (status IN ('ORDERED', 'PERFORMED', 'REPORTED', 'VERIFIED', 'CANCELLED')),
    -- Four-eyes: the person who verifies is never the person who interpreted.
    CONSTRAINT ck_procedure_studies_four_eyes CHECK (verified_by IS NULL OR reported_by IS NULL OR verified_by <> reported_by)
);
CREATE INDEX idx_procedure_studies_worklist ON procedure_studies (tenant_id, hospital_id, status, ordered_at DESC);
CREATE INDEX idx_procedure_studies_patient ON procedure_studies (tenant_id, patient_id, ordered_at DESC);

-- Procedure orders that are still open (for example an ECG ordered before this release) join the worklist.
INSERT INTO procedure_studies (id, tenant_id, hospital_id, clinical_order_id, encounter_id, admission_id, patient_id,
                               patient_name, patient_uhid, order_number, service_id, service_code, service_name, priority,
                               clinical_notes, ordering_doctor_id, ordering_doctor_name, ordered_at, status,
                               created_at, updated_at, version)
SELECT gen_random_uuid(), o.tenant_id, o.hospital_id, o.id, e.id, e.admission_id, o.patient_id,
       e.patient_name, e.patient_uhid, o.order_number, o.service_id, o.service_code, o.service_name, o.priority,
       o.clinical_notes, e.doctor_id, e.doctor_name, o.ordered_at, 'ORDERED', NOW(), NOW(), 0
FROM clinical_orders o
JOIN encounters e ON e.id = o.encounter_id
WHERE o.order_type = 'PROCEDURE' AND o.status = 'ORDERED';

-- Diagnostic packages: each component is its own order (own worklist, verification and report); the package is
-- charged once. Components ordered together share this id.
ALTER TABLE clinical_orders ADD COLUMN package_order_id UUID;
CREATE INDEX idx_clinical_orders_package ON clinical_orders (package_order_id) WHERE package_order_id IS NOT NULL;
