-- Phase 18 (1/2): administration levels of roles. An administrator may create, change and assign only roles BELOW
-- their own level (prevents creating or granting an equal or higher administrative role, and self-promotion).
-- Clinical roles stay at the operational level: an administrative level never confers clinical qualifications.
--   100 Platform super administrator (prime)   90 Platform administrator
--    80 Tenant super administrator             75 Tenant administrator
--    70 Hospital super administrator           60 Hospital administrator
--    50 Department head / department admin     10 Operational and clinical staff (default for new roles)
--     0 MOMS Patient app accounts
ALTER TABLE auth_roles ADD COLUMN IF NOT EXISTS admin_level INTEGER NOT NULL DEFAULT 10;
ALTER TABLE auth_roles DROP CONSTRAINT IF EXISTS ck_auth_roles_admin_level;
ALTER TABLE auth_roles ADD CONSTRAINT ck_auth_roles_admin_level CHECK (admin_level BETWEEN 0 AND 100);

UPDATE auth_roles SET admin_level = CASE upper(code)
        WHEN 'PRIME_SUPER_ADMIN' THEN 100
        WHEN 'PLATFORM_ADMIN' THEN 90
        WHEN 'TENANT_SUPER_ADMIN' THEN 80
        WHEN 'TENANT_ADMIN' THEN 75
        WHEN 'HOSPITAL_SUPER_ADMIN' THEN 70
        WHEN 'HOSPITAL_ADMIN' THEN 60
        WHEN 'MEDICAL_SUPERINTENDENT' THEN 60
        WHEN 'DEPARTMENT_HEAD' THEN 50
        WHEN 'DEPARTMENT_ADMIN' THEN 50
        WHEN 'HOD' THEN 50
        WHEN 'HEALTHCARE_USER_CONSUMER' THEN 0
        ELSE admin_level END,
    updated_at = NOW()
WHERE upper(code) IN ('PRIME_SUPER_ADMIN', 'PLATFORM_ADMIN', 'TENANT_SUPER_ADMIN', 'TENANT_ADMIN', 'HOSPITAL_SUPER_ADMIN',
                      'HOSPITAL_ADMIN', 'MEDICAL_SUPERINTENDENT', 'DEPARTMENT_HEAD', 'DEPARTMENT_ADMIN', 'HOD',
                      'HEALTHCARE_USER_CONSUMER');

-- Phase 18 (2/2): MOMS Patient app users may upload reports from outside diagnostic centres to their own record.
INSERT INTO auth_permissions (id, code, module_code, resource_code, action_code, description, status, created_at, updated_at, version)
VALUES ('10000000-0000-0000-0006-000000000005', 'patient.self.upload', 'PATIENT_SELF', 'own_external_reports', 'upload',
        'Upload reports from outside diagnostic centres to the records of patients linked to my app account', 'ACTIVE', NOW(), NOW(), 0)
ON CONFLICT (code) DO NOTHING;

UPDATE auth_permissions
SET display_name = 'Upload outside diagnostic reports',
    description = 'Upload reports from outside diagnostic centres to the records of patients linked to my app account.',
    submodule_code = 'SELF_SERVICE', submodule_name = 'Patient self-service', scope_type = 'SELF',
    protected_permission = TRUE, category = 'CREATE', display_order = 1823, updated_at = NOW()
WHERE code = 'patient.self.upload';

INSERT INTO auth_role_permissions (id, role_id, permission_id, effect, status, created_at, updated_at, version)
SELECT gen_random_uuid(), r.id, p.id, 'ALLOW', 'ACTIVE', NOW(), NOW(), 0
FROM auth_roles r JOIN auth_permissions p ON p.code = 'patient.self.upload'
WHERE r.code = 'HEALTHCARE_USER_CONSUMER'
  AND NOT EXISTS (SELECT 1 FROM auth_role_permissions x WHERE x.role_id = r.id AND x.permission_id = p.id);
