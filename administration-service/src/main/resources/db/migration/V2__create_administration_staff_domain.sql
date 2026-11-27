CREATE TABLE staff (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    person_id UUID,
    employee_code VARCHAR(60) NOT NULL,
    first_name VARCHAR(100) NOT NULL,
    middle_name VARCHAR(100),
    last_name VARCHAR(100) NOT NULL,
    display_name VARCHAR(220) NOT NULL,
    staff_type VARCHAR(50) NOT NULL,
    employment_type VARCHAR(40) NOT NULL,
    designation VARCHAR(120),
    job_title VARCHAR(160),
    work_email VARCHAR(200),
    mobile VARCHAR(30),
    alternate_mobile VARCHAR(30),
    joining_date DATE NOT NULL,
    end_date DATE,
    status VARCHAR(30) NOT NULL,
    reporting_manager_staff_id UUID,
    reporting_manager_display_name VARCHAR(220),
    primary_hospital_id UUID,
    primary_hospital_name VARCHAR(220),
    primary_department_id UUID,
    primary_department_name VARCHAR(220),
    notes VARCHAR(1000),
    deleted BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uk_staff_tenant_employee UNIQUE (tenant_id, employee_code),
    CONSTRAINT fk_staff_manager FOREIGN KEY (reporting_manager_staff_id) REFERENCES staff(id)
);
CREATE INDEX idx_staff_tenant_type_status ON staff(tenant_id, staff_type, status);
CREATE INDEX idx_staff_primary_hospital ON staff(primary_hospital_id);
CREATE INDEX idx_staff_primary_department ON staff(primary_department_id);
CREATE INDEX idx_staff_display_name ON staff(display_name);

CREATE TABLE staff_hospital_assignments (
    id UUID PRIMARY KEY, staff_id UUID NOT NULL REFERENCES staff(id), tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL, hospital_name VARCHAR(220) NOT NULL, assignment_role VARCHAR(120), designation VARCHAR(120),
    start_date DATE NOT NULL, end_date DATE, primary_assignment BOOLEAN NOT NULL DEFAULT FALSE, active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL, updated_at TIMESTAMPTZ NOT NULL, created_by UUID, updated_by UUID, version BIGINT NOT NULL DEFAULT 0
);
CREATE INDEX idx_staff_hospital_active ON staff_hospital_assignments(staff_id,hospital_id,active);
CREATE INDEX idx_hospital_staff_active ON staff_hospital_assignments(hospital_id,active);

CREATE TABLE staff_department_assignments (
    id UUID PRIMARY KEY, staff_id UUID NOT NULL REFERENCES staff(id), hospital_id UUID NOT NULL, hospital_name VARCHAR(220) NOT NULL,
    department_id UUID NOT NULL, department_name VARCHAR(220) NOT NULL, role_title VARCHAR(140), start_date DATE NOT NULL, end_date DATE,
    primary_assignment BOOLEAN NOT NULL DEFAULT FALSE, active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL, updated_at TIMESTAMPTZ NOT NULL, created_by UUID, updated_by UUID, version BIGINT NOT NULL DEFAULT 0
);
CREATE INDEX idx_staff_department_active ON staff_department_assignments(staff_id,department_id,active);
CREATE INDEX idx_department_staff_active ON staff_department_assignments(department_id,active);

CREATE TABLE staff_professional_profiles (
    id UUID PRIMARY KEY, staff_id UUID NOT NULL UNIQUE REFERENCES staff(id), profession_type VARCHAR(50) NOT NULL,
    primary_specialty VARCHAR(180), secondary_specialty VARCHAR(180), registration_council VARCHAR(180), registration_number VARCHAR(120), registration_region VARCHAR(120),
    registration_valid_from DATE, registration_valid_until DATE, prescribing_authority BOOLEAN NOT NULL DEFAULT FALSE, clinical_privileges VARCHAR(2000),
    verified BOOLEAN NOT NULL DEFAULT FALSE, verified_at TIMESTAMPTZ, verified_by UUID,
    created_at TIMESTAMPTZ NOT NULL, updated_at TIMESTAMPTZ NOT NULL, created_by UUID, updated_by UUID, version BIGINT NOT NULL DEFAULT 0
);

CREATE TABLE staff_qualifications (
    id UUID PRIMARY KEY, staff_id UUID NOT NULL REFERENCES staff(id), qualification_type VARCHAR(80) NOT NULL, degree_name VARCHAR(180) NOT NULL,
    field_of_study VARCHAR(180), institution_name VARCHAR(220) NOT NULL, university_name VARCHAR(220), country VARCHAR(120), completed_year INTEGER,
    certificate_number VARCHAR(120), verified BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL, updated_at TIMESTAMPTZ NOT NULL, created_by UUID, updated_by UUID, version BIGINT NOT NULL DEFAULT 0
);
CREATE INDEX idx_staff_qualification ON staff_qualifications(staff_id,completed_year);

CREATE TABLE staff_documents (
    id UUID PRIMARY KEY, staff_id UUID NOT NULL REFERENCES staff(id), document_type VARCHAR(60) NOT NULL, document_name VARCHAR(180) NOT NULL,
    document_number VARCHAR(120), file_name VARCHAR(255), storage_key VARCHAR(500), issue_date DATE, expiry_date DATE, verified BOOLEAN NOT NULL DEFAULT FALSE, notes VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL, updated_at TIMESTAMPTZ NOT NULL, created_by UUID, updated_by UUID, version BIGINT NOT NULL DEFAULT 0
);
CREATE INDEX idx_staff_documents ON staff_documents(staff_id,document_type);

CREATE TABLE staff_emergency_contacts (
    id UUID PRIMARY KEY, staff_id UUID NOT NULL REFERENCES staff(id), contact_name VARCHAR(180) NOT NULL, relationship VARCHAR(80) NOT NULL,
    mobile VARCHAR(30) NOT NULL, alternate_mobile VARCHAR(30), primary_contact BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL, updated_at TIMESTAMPTZ NOT NULL, created_by UUID, updated_by UUID, version BIGINT NOT NULL DEFAULT 0
);

CREATE TABLE staff_shift_assignments (
    id UUID PRIMARY KEY, staff_id UUID NOT NULL REFERENCES staff(id), hospital_id UUID NOT NULL, hospital_name VARCHAR(220) NOT NULL,
    department_id UUID, department_name VARCHAR(220), shift_name VARCHAR(120) NOT NULL, day_of_week VARCHAR(20) NOT NULL, start_time TIME NOT NULL, end_time TIME NOT NULL,
    effective_from DATE NOT NULL, effective_to DATE, active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL, updated_at TIMESTAMPTZ NOT NULL, created_by UUID, updated_by UUID, version BIGINT NOT NULL DEFAULT 0
);
CREATE INDEX idx_staff_shift_active ON staff_shift_assignments(staff_id,active,day_of_week);

CREATE TABLE staff_leave_records (
    id UUID PRIMARY KEY, staff_id UUID NOT NULL REFERENCES staff(id), leave_type VARCHAR(40) NOT NULL, from_date DATE NOT NULL, to_date DATE NOT NULL,
    reason VARCHAR(1000) NOT NULL, status VARCHAR(30) NOT NULL, approver_staff_id UUID, approver_display_name VARCHAR(220), decision_at TIMESTAMPTZ, decision_notes VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL, updated_at TIMESTAMPTZ NOT NULL, created_by UUID, updated_by UUID, version BIGINT NOT NULL DEFAULT 0
);
CREATE INDEX idx_staff_leave ON staff_leave_records(staff_id,from_date,status);

CREATE TABLE staff_status_history (
    id UUID PRIMARY KEY, staff_id UUID NOT NULL REFERENCES staff(id), from_status VARCHAR(30), to_status VARCHAR(30) NOT NULL,
    reason VARCHAR(500) NOT NULL, changed_by UUID NOT NULL,
    created_at TIMESTAMPTZ NOT NULL, updated_at TIMESTAMPTZ NOT NULL, created_by UUID, updated_by UUID, version BIGINT NOT NULL DEFAULT 0
);
CREATE INDEX idx_staff_status_history ON staff_status_history(staff_id,created_at);

CREATE TABLE staff_audit_logs (
    id UUID PRIMARY KEY, tenant_id UUID NOT NULL, hospital_id UUID, staff_id UUID NOT NULL, actor_id UUID NOT NULL,
    action VARCHAR(100) NOT NULL, entity_type VARCHAR(100) NOT NULL, entity_id UUID, description VARCHAR(1000), correlation_id VARCHAR(100),
    created_at TIMESTAMPTZ NOT NULL, updated_at TIMESTAMPTZ NOT NULL, created_by UUID, updated_by UUID, version BIGINT NOT NULL DEFAULT 0
);
CREATE INDEX idx_staff_audit ON staff_audit_logs(staff_id,created_at);
