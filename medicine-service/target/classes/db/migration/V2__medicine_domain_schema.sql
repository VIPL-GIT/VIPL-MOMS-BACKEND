-- medicine-service: domain schema (generated from the service domain spec; reviewed and versioned).

CREATE TABLE medicines (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    medicine_code VARCHAR(40) NOT NULL,
    name VARCHAR(200) NOT NULL,
    generic_name VARCHAR(200) NOT NULL,
    brand_name VARCHAR(200),
    manufacturer VARCHAR(200),
    strength VARCHAR(60) NOT NULL,
    dosage_form VARCHAR(40) NOT NULL,
    unit_of_issue VARCHAR(30) NOT NULL,
    schedule_category VARCHAR(40) NOT NULL DEFAULT 'NONE',
    controlled_substance BOOLEAN NOT NULL DEFAULT FALSE,
    high_alert BOOLEAN NOT NULL DEFAULT FALSE,
    requires_cold_chain BOOLEAN NOT NULL DEFAULT FALSE,
    hsn_code VARCHAR(8),
    gst_percent NUMERIC(5,2) NOT NULL DEFAULT 12,
    mrp NUMERIC(12,2),
    billing_service_id UUID,
    warnings VARCHAR(2000),
    status VARCHAR(40) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_medicines_dosage_form CHECK (dosage_form IN ('TABLET', 'CAPSULE', 'SYRUP', 'SUSPENSION', 'INJECTION', 'INFUSION', 'OINTMENT', 'CREAM', 'GEL', 'DROPS', 'INHALER', 'POWDER', 'SUPPOSITORY', 'PATCH', 'SPRAY', 'OTHER')),
    CONSTRAINT ck_medicines_schedule_category CHECK (schedule_category IN ('OTC', 'H', 'H1', 'X', 'G', 'NONE')),
    CONSTRAINT ck_medicines_gst_percent_min CHECK (gst_percent IS NULL OR gst_percent >= 0),
    CONSTRAINT ck_medicines_mrp_min CHECK (mrp IS NULL OR mrp >= 0),
    CONSTRAINT ck_medicines_status CHECK (status IN ('ACTIVE', 'INACTIVE', 'DISCONTINUED'))
);
CREATE INDEX idx_medicines_scope ON medicines (tenant_id, status);
CREATE UNIQUE INDEX uk_medicines_medicine_code ON medicines (tenant_id, lower(medicine_code));

CREATE TABLE medicine_ingredients (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    medicine_id UUID NOT NULL REFERENCES medicines(id),
    ingredient_name VARCHAR(200) NOT NULL,
    amount VARCHAR(60),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uk_medicine_ingredient UNIQUE (medicine_id, ingredient_name)
);
CREATE INDEX idx_medicine_ingredients_scope ON medicine_ingredients (tenant_id);
CREATE INDEX idx_medicine_ingredients_medicine_id ON medicine_ingredients (medicine_id);
