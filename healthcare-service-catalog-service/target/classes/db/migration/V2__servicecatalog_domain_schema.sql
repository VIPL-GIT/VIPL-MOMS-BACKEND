-- healthcare-service-catalog-service: domain schema (generated from the service domain spec; reviewed and versioned).

CREATE TABLE service_categories (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    code VARCHAR(40) NOT NULL,
    name VARCHAR(150) NOT NULL,
    description VARCHAR(500),
    status VARCHAR(40) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_service_categories_status CHECK (status IN ('ACTIVE', 'INACTIVE'))
);
CREATE INDEX idx_service_categories_scope ON service_categories (tenant_id, hospital_id, status);
CREATE UNIQUE INDEX uk_service_categories_code ON service_categories (tenant_id, hospital_id, lower(code));

CREATE TABLE healthcare_services (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    code VARCHAR(40) NOT NULL,
    name VARCHAR(200) NOT NULL,
    category_id UUID NOT NULL REFERENCES service_categories(id),
    service_type VARCHAR(40) NOT NULL,
    department_id UUID,
    description VARCHAR(1000),
    base_price NUMERIC(12,2) NOT NULL,
    tax_percent NUMERIC(5,2) NOT NULL DEFAULT 0,
    hsn_sac_code VARCHAR(12),
    duration_minutes INTEGER,
    requires_appointment BOOLEAN NOT NULL DEFAULT FALSE,
    requires_consent BOOLEAN NOT NULL DEFAULT FALSE,
    discount_allowed BOOLEAN NOT NULL DEFAULT TRUE,
    status VARCHAR(40) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_healthcare_services_service_type CHECK (service_type IN ('CONSULTATION', 'PROCEDURE', 'LAB_TEST', 'IMAGING', 'BED_CHARGE', 'NURSING', 'SURGERY', 'THERAPY', 'EMERGENCY', 'PACKAGE', 'OTHER')),
    CONSTRAINT ck_healthcare_services_base_price_min CHECK (base_price IS NULL OR base_price >= 0),
    CONSTRAINT ck_healthcare_services_tax_percent_min CHECK (tax_percent IS NULL OR tax_percent >= 0),
    CONSTRAINT ck_healthcare_services_duration_minutes_min CHECK (duration_minutes IS NULL OR duration_minutes >= 0),
    CONSTRAINT ck_healthcare_services_status CHECK (status IN ('ACTIVE', 'INACTIVE'))
);
CREATE INDEX idx_healthcare_services_scope ON healthcare_services (tenant_id, hospital_id, status);
CREATE INDEX idx_healthcare_services_category_id ON healthcare_services (category_id);
CREATE UNIQUE INDEX uk_healthcare_services_code ON healthcare_services (tenant_id, hospital_id, lower(code));

CREATE TABLE price_list_entries (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    service_id UUID NOT NULL REFERENCES healthcare_services(id),
    tariff_class VARCHAR(40) NOT NULL,
    price NUMERIC(12,2) NOT NULL,
    effective_from DATE NOT NULL,
    effective_to DATE,
    status VARCHAR(40) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_price_list_entries_tariff_class CHECK (tariff_class IN ('GENERAL', 'SEMI_PRIVATE', 'PRIVATE', 'ICU', 'INSURANCE', 'CORPORATE', 'GOVERNMENT_SCHEME', 'STAFF')),
    CONSTRAINT ck_price_list_entries_price_min CHECK (price IS NULL OR price >= 0),
    CONSTRAINT ck_price_list_entries_status CHECK (status IN ('ACTIVE', 'INACTIVE')),
    CONSTRAINT ck_price_list_dates CHECK (effective_to IS NULL OR effective_to >= effective_from)
);
CREATE INDEX idx_price_list_entries_scope ON price_list_entries (tenant_id, hospital_id, status);
CREATE INDEX idx_price_list_entries_service_id ON price_list_entries (service_id);

CREATE TABLE service_packages (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    code VARCHAR(40) NOT NULL,
    name VARCHAR(200) NOT NULL,
    description VARCHAR(1000),
    package_price NUMERIC(12,2) NOT NULL,
    tax_percent NUMERIC(5,2) NOT NULL DEFAULT 0,
    validity_days INTEGER,
    status VARCHAR(40) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_service_packages_package_price_min CHECK (package_price IS NULL OR package_price >= 0),
    CONSTRAINT ck_service_packages_tax_percent_min CHECK (tax_percent IS NULL OR tax_percent >= 0),
    CONSTRAINT ck_service_packages_validity_days_min CHECK (validity_days IS NULL OR validity_days >= 1),
    CONSTRAINT ck_service_packages_status CHECK (status IN ('ACTIVE', 'INACTIVE'))
);
CREATE INDEX idx_service_packages_scope ON service_packages (tenant_id, hospital_id, status);
CREATE UNIQUE INDEX uk_service_packages_code ON service_packages (tenant_id, hospital_id, lower(code));

CREATE TABLE service_package_items (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    service_package_id UUID NOT NULL REFERENCES service_packages(id),
    service_id UUID NOT NULL REFERENCES healthcare_services(id),
    quantity INTEGER NOT NULL,
    notes VARCHAR(300),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_service_package_items_quantity_min CHECK (quantity IS NULL OR quantity >= 1),
    CONSTRAINT uk_package_item UNIQUE (service_package_id, service_id)
);
CREATE INDEX idx_service_package_items_scope ON service_package_items (tenant_id, hospital_id);
CREATE INDEX idx_service_package_items_service_package_id ON service_package_items (service_package_id);
CREATE INDEX idx_service_package_items_service_id ON service_package_items (service_id);
