-- Phase 18: reports from outside diagnostic centres, uploaded by patients (MOMS Patient app) or recorded by staff.
-- They belong to the patient (not to one hospital) and are never treated as verified results of this hospital.
-- The original file is kept unchanged; doctors' review notes are an append-only history.
CREATE TABLE IF NOT EXISTS external_diagnostic_reports (
    id                    UUID PRIMARY KEY,
    tenant_id             UUID         NOT NULL,
    patient_id            UUID         NOT NULL,
    hospital_id           UUID,
    category              VARCHAR(30)  NOT NULL,
    title                 VARCHAR(250) NOT NULL,
    investigation_type    VARCHAR(150),
    diagnostic_center     VARCHAR(250) NOT NULL,
    report_date           DATE         NOT NULL,
    ordering_doctor       VARCHAR(200),
    notes                 VARCHAR(2000),
    file_id               UUID         NOT NULL,
    content_type          VARCHAR(100),
    size_bytes            BIGINT,
    source                VARCHAR(20)  NOT NULL,
    status                VARCHAR(20)  NOT NULL DEFAULT 'SUBMITTED',
    uploaded_by           UUID,
    uploaded_by_name      VARCHAR(200),
    last_reviewed_at      TIMESTAMPTZ,
    last_reviewed_by_name VARCHAR(200),
    error_reason          VARCHAR(500),
    created_at            TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at            TIMESTAMPTZ  NOT NULL DEFAULT now(),
    version               BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT ck_external_reports_category CHECK (category IN ('XRAY', 'CT', 'MRI', 'ULTRASOUND', 'ECG', 'BLOOD_TEST',
        'PATHOLOGY', 'OTHER')),
    CONSTRAINT ck_external_reports_source CHECK (source IN ('PATIENT_UPLOADED', 'STAFF_RECORDED')),
    CONSTRAINT ck_external_reports_status CHECK (status IN ('SUBMITTED', 'REVIEWED', 'ENTERED_IN_ERROR')),
    CONSTRAINT ck_external_reports_error CHECK (status <> 'ENTERED_IN_ERROR' OR error_reason IS NOT NULL)
);
CREATE INDEX IF NOT EXISTS idx_external_reports_patient ON external_diagnostic_reports (tenant_id, patient_id, report_date DESC);
CREATE UNIQUE INDEX IF NOT EXISTS uk_external_reports_file ON external_diagnostic_reports (file_id);

CREATE TABLE IF NOT EXISTS external_report_reviews (
    id            UUID PRIMARY KEY,
    report_id     UUID          NOT NULL REFERENCES external_diagnostic_reports (id),
    tenant_id     UUID          NOT NULL,
    hospital_id   UUID,
    reviewer_id   UUID,
    reviewer_name VARCHAR(200),
    note          VARCHAR(4000) NOT NULL,
    encounter_id  UUID,
    created_at    TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX IF NOT EXISTS idx_external_report_reviews_report ON external_report_reviews (report_id, created_at);
