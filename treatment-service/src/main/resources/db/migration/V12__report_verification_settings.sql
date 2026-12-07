-- Per-hospital choice: must a second person verify reports (default), or may the person who entered them verify?
-- Kept in this service so verifying never depends on another service. No row = second person required.
CREATE TABLE report_verification_settings (
    id                     UUID PRIMARY KEY,
    tenant_id              UUID         NOT NULL,
    hospital_id            UUID         NOT NULL,
    area                   VARCHAR(20)  NOT NULL,
    second_person_required BOOLEAN      NOT NULL DEFAULT TRUE,
    reason                 VARCHAR(500) NOT NULL,
    updated_by             UUID,
    updated_by_name        VARCHAR(200) NOT NULL,
    created_at             TIMESTAMPTZ  NOT NULL,
    updated_at             TIMESTAMPTZ  NOT NULL,
    version                BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT ck_report_verification_area CHECK (area IN ('LABORATORY', 'IMAGING', 'PROCEDURE')),
    CONSTRAINT ux_report_verification_settings UNIQUE (tenant_id, hospital_id, area)
);

-- The second-person rule for procedure/ECG reports is now the hospital's choice (checked in ProcedureStudyService
-- against report_verification_settings), so the database no longer forbids the interpreting clinician verifying.
ALTER TABLE procedure_studies DROP CONSTRAINT IF EXISTS ck_procedure_studies_four_eyes;
