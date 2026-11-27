CREATE TABLE departments (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    parent_department_id UUID,
    department_code VARCHAR(60) NOT NULL,
    department_name VARCHAR(180) NOT NULL,
    short_name VARCHAR(80),
    department_type VARCHAR(40) NOT NULL,
    status VARCHAR(30) NOT NULL,
    description VARCHAR(1000),
    email VARCHAR(200),
    phone VARCHAR(30),
    cost_center_code VARCHAR(80),
    head_staff_id UUID,
    head_staff_display_name VARCHAR(180),
    deleted BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uk_department_hospital_code UNIQUE (hospital_id, department_code),
    CONSTRAINT fk_department_parent FOREIGN KEY (parent_department_id) REFERENCES departments(id)
);

CREATE INDEX idx_department_tenant_hospital ON departments(tenant_id, hospital_id);
CREATE INDEX idx_department_parent ON departments(parent_department_id);
CREATE INDEX idx_department_status ON departments(status);

CREATE TABLE department_head_assignments (
    id UUID PRIMARY KEY,
    department_id UUID NOT NULL REFERENCES departments(id),
    staff_id UUID NOT NULL,
    staff_display_name VARCHAR(180) NOT NULL,
    started_on DATE NOT NULL,
    ended_on DATE,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    notes VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0
);
CREATE INDEX idx_department_head_active ON department_head_assignments(department_id, active);

CREATE TABLE department_specialties (
    id UUID PRIMARY KEY,
    department_id UUID NOT NULL REFERENCES departments(id),
    specialty_code VARCHAR(60) NOT NULL,
    specialty_name VARCHAR(180) NOT NULL,
    description VARCHAR(500),
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uk_department_specialty_code UNIQUE (department_id, specialty_code)
);

CREATE TABLE department_service_mappings (
    id UUID PRIMARY KEY,
    department_id UUID NOT NULL REFERENCES departments(id),
    healthcare_service_id UUID NOT NULL,
    service_code VARCHAR(80),
    service_name VARCHAR(180) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uk_department_healthcare_service UNIQUE (department_id, healthcare_service_id)
);

CREATE TABLE department_location_mappings (
    id UUID PRIMARY KEY,
    department_id UUID NOT NULL REFERENCES departments(id),
    service_location_id UUID NOT NULL,
    location_code VARCHAR(80),
    location_name VARCHAR(180) NOT NULL,
    location_type VARCHAR(80),
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uk_department_service_location UNIQUE (department_id, service_location_id)
);

CREATE TABLE department_status_history (
    id UUID PRIMARY KEY,
    department_id UUID NOT NULL REFERENCES departments(id),
    from_status VARCHAR(30),
    to_status VARCHAR(30) NOT NULL,
    reason VARCHAR(500) NOT NULL,
    changed_by UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0
);
CREATE INDEX idx_department_status_history ON department_status_history(department_id, created_at);

CREATE TABLE department_audit_logs (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    department_id UUID NOT NULL,
    actor_id UUID NOT NULL,
    action VARCHAR(100) NOT NULL,
    entity_type VARCHAR(100) NOT NULL,
    entity_id UUID,
    description VARCHAR(1000),
    correlation_id VARCHAR(100),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0
);
CREATE INDEX idx_department_audit ON department_audit_logs(department_id, created_at);
