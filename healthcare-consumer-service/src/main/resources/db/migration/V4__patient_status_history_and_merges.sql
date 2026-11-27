-- Patient lifecycle history (every status change with its reason) and supervised merges.

CREATE TABLE patient_status_history (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    patient_id UUID NOT NULL REFERENCES patients(id),
    hospital_id UUID,
    from_status VARCHAR(20) NOT NULL,
    to_status VARCHAR(20) NOT NULL,
    reason VARCHAR(500),
    changed_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0
);
CREATE INDEX idx_patient_status_history_patient ON patient_status_history (tenant_id, patient_id, changed_at DESC);

CREATE TABLE patient_merges (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    source_patient_id UUID NOT NULL REFERENCES patients(id),
    survivor_patient_id UUID NOT NULL REFERENCES patients(id),
    hospital_id UUID,
    reason VARCHAR(500) NOT NULL,
    moved_registrations INT NOT NULL DEFAULT 0,
    moved_contacts INT NOT NULL DEFAULT 0,
    filled_fields VARCHAR(500),
    merged_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_patient_merges_distinct CHECK (source_patient_id <> survivor_patient_id),
    CONSTRAINT uk_patient_merges_source UNIQUE (source_patient_id)
);
CREATE INDEX idx_patient_merges_survivor ON patient_merges (tenant_id, survivor_patient_id);

-- Existing status changes have no history rows; the merge source keeps its MERGED status.
