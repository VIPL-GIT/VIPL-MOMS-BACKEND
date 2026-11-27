-- Administration-managed staff access provisioning.
-- Staff employment/business data remains owned by Administration Service.
-- Auth Service stores only the authentication binding and authorization context.

ALTER TABLE auth_user_accounts
    ADD COLUMN IF NOT EXISTS staff_id UUID,
    ADD COLUMN IF NOT EXISTS primary_department_id UUID,
    ADD COLUMN IF NOT EXISTS web_access_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN IF NOT EXISTS mobile_access_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    ADD COLUMN IF NOT EXISTS administration_managed BOOLEAN NOT NULL DEFAULT FALSE;

CREATE UNIQUE INDEX IF NOT EXISTS ux_auth_user_staff_id
    ON auth_user_accounts(staff_id)
    WHERE staff_id IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_auth_user_staff_scope
    ON auth_user_accounts(organization_id, primary_hospital_id, primary_department_id)
    WHERE staff_id IS NOT NULL;

CREATE TABLE IF NOT EXISTS auth_staff_authority_grants (
    id UUID PRIMARY KEY,
    user_account_id UUID NOT NULL,
    authority_code VARCHAR(160) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT fk_staff_authority_user
        FOREIGN KEY(user_account_id) REFERENCES auth_user_accounts(id) ON DELETE CASCADE,
    CONSTRAINT uk_staff_authority_user_code
        UNIQUE(user_account_id, authority_code)
);

CREATE INDEX IF NOT EXISTS idx_staff_authority_user
    ON auth_staff_authority_grants(user_account_id);

-- Common Administration staff role catalog. These roles intentionally carry
-- no global permissions here; per-staff module authorities are synchronized
-- separately from Administration Service.
INSERT INTO auth_roles
(id, code, name, description, system_defined, status, created_at, updated_at, version)
VALUES
(gen_random_uuid(), 'DOCTOR', 'Doctor', 'Administration-managed clinical doctor role', TRUE, 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'NURSE', 'Nurse', 'Administration-managed nursing role', TRUE, 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'PHARMACIST', 'Pharmacist', 'Administration-managed pharmacy role', TRUE, 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'LAB_TECHNICIAN', 'Lab Technician', 'Administration-managed laboratory role', TRUE, 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'RADIOLOGY_TECHNICIAN', 'Radiology Technician', 'Administration-managed radiology role', TRUE, 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'THERAPIST', 'Therapist', 'Administration-managed therapist role', TRUE, 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'PHYSIOTHERAPIST', 'Physiotherapist', 'Administration-managed physiotherapy role', TRUE, 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'DIETITIAN', 'Dietitian', 'Administration-managed dietitian role', TRUE, 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'COUNSELLOR', 'Counsellor', 'Administration-managed counsellor role', TRUE, 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'PARAMEDIC', 'Paramedic', 'Administration-managed paramedic role', TRUE, 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'ADMINISTRATOR', 'Administrator', 'Administration-managed hospital operations role', TRUE, 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'RECEPTIONIST', 'Receptionist', 'Administration-managed receptionist role', TRUE, 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'HR', 'Human Resources', 'Administration-managed HR role', TRUE, 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'FINANCE', 'Finance', 'Administration-managed finance role', TRUE, 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'BILLING', 'Billing', 'Administration-managed billing role', TRUE, 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'IT', 'IT', 'Administration-managed IT role', TRUE, 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'SECURITY', 'Security', 'Administration-managed security role', TRUE, 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'HOUSEKEEPING', 'Housekeeping', 'Administration-managed housekeeping role', TRUE, 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'DRIVER', 'Driver', 'Administration-managed driver role', TRUE, 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'SUPPORT_STAFF', 'Support Staff', 'Administration-managed support role', TRUE, 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'OTHER', 'Other Staff', 'Administration-managed other staff role', TRUE, 'ACTIVE', NOW(), NOW(), 0)
ON CONFLICT (code) DO NOTHING;
