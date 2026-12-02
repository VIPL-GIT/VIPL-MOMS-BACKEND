-- Phase 23: consolidated clinical summaries — one OPD Visit Summary per outpatient encounter and one IPD Discharge
-- Summary per admission, each with versions. A version is DRAFT while a doctor prepares it, FINAL once signed (then
-- immutable: snapshot, clinician text and PDF never change) and SUPERSEDED when an amendment is finalized.
-- source_id points to the encounter (treatment-service) or admission (admission-service): a logical reference, not a
-- foreign key, because those records live in other services' databases.
CREATE TABLE clinical_summaries (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    patient_id UUID NOT NULL,
    summary_type VARCHAR(30) NOT NULL,
    source_type VARCHAR(20) NOT NULL,
    source_id UUID NOT NULL,
    summary_number VARCHAR(80) NOT NULL,
    version_number INT NOT NULL,
    status VARCHAR(20) NOT NULL,
    patient_name VARCHAR(250),
    patient_uhid VARCHAR(60),
    department_name VARCHAR(200),
    doctor_name VARCHAR(200),
    period_start TIMESTAMPTZ,
    period_end TIMESTAMPTZ,
    snapshot JSONB NOT NULL,
    snapshot_sha256 VARCHAR(64) NOT NULL,
    clinician_input JSONB NOT NULL,
    generated_at TIMESTAMPTZ NOT NULL,
    generated_by UUID,
    generated_by_name VARCHAR(200),
    finalized_at TIMESTAMPTZ,
    finalized_by UUID,
    finalized_by_name VARCHAR(200),
    signature_block JSONB,
    pdf_storage_key VARCHAR(500),
    pdf_sha256 VARCHAR(64),
    pdf_size_bytes BIGINT,
    amendment_reason VARCHAR(1000),
    supersedes_id UUID REFERENCES clinical_summaries (id),
    superseded_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    row_version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_clinical_summaries_type CHECK (summary_type IN ('OPD_VISIT_SUMMARY', 'IPD_DISCHARGE_SUMMARY')),
    CONSTRAINT ck_clinical_summaries_source CHECK (
        (summary_type = 'OPD_VISIT_SUMMARY' AND source_type = 'ENCOUNTER') OR
        (summary_type = 'IPD_DISCHARGE_SUMMARY' AND source_type = 'ADMISSION')),
    CONSTRAINT ck_clinical_summaries_status CHECK (status IN ('DRAFT', 'FINAL', 'SUPERSEDED')),
    CONSTRAINT ck_clinical_summaries_final CHECK (status = 'DRAFT' OR
        (finalized_at IS NOT NULL AND pdf_storage_key IS NOT NULL AND pdf_sha256 IS NOT NULL)),
    CONSTRAINT ck_clinical_summaries_amendment CHECK (version_number = 1 OR amendment_reason IS NOT NULL),
    CONSTRAINT uq_clinical_summaries_version UNIQUE (source_type, source_id, version_number)
);
-- At most one draft and one current final per source.
CREATE UNIQUE INDEX uq_clinical_summaries_one_draft ON clinical_summaries (source_type, source_id) WHERE status = 'DRAFT';
CREATE UNIQUE INDEX uq_clinical_summaries_one_final ON clinical_summaries (source_type, source_id) WHERE status = 'FINAL';
CREATE INDEX idx_clinical_summaries_patient ON clinical_summaries (tenant_id, patient_id, status, period_start DESC);
CREATE INDEX idx_clinical_summaries_hospital ON clinical_summaries (tenant_id, hospital_id, status, updated_at DESC);

-- Who did what to a summary (generated, refreshed, edited, finalized, amendment started, superseded, downloaded).
CREATE TABLE clinical_summary_events (
    id UUID PRIMARY KEY,
    summary_id UUID NOT NULL REFERENCES clinical_summaries (id),
    event VARCHAR(30) NOT NULL,
    actor_id UUID,
    actor_name VARCHAR(200),
    occurred_at TIMESTAMPTZ NOT NULL,
    note VARCHAR(1000)
);
CREATE INDEX idx_clinical_summary_events ON clinical_summary_events (summary_id, occurred_at);
