-- Per-hospital choice for stores approvals: must a requisition or purchase order be approved by someone other than the person
-- who raised it (default), or may that person approve it? No row = a second person is required.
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
    CONSTRAINT ck_inventory_second_person_area CHECK (area IN ('REQUISITION', 'PURCHASE_ORDER')),
    CONSTRAINT ux_inventory_second_person UNIQUE (tenant_id, hospital_id, area)
);
