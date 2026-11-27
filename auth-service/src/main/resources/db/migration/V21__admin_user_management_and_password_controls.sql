-- Administrator user management: edit / archive users, set or reset passwords,
-- edit / archive roles, revoke role and permission assignments.

-- Admin-assigned (temporary) passwords must be changed by the user at next sign-in.
ALTER TABLE auth_password_credentials
    ADD COLUMN IF NOT EXISTS change_required BOOLEAN NOT NULL DEFAULT FALSE;

INSERT INTO auth_permissions(id, code, module_code, resource_code, action_code, description, status, created_at, updated_at, version) VALUES
('10000000-0000-0000-0021-000000000001','hospital.user.update','AUTH','hospital_user','update','Edit hospital user accounts','ACTIVE',NOW(),NOW(),0),
('10000000-0000-0000-0021-000000000002','hospital.user.delete','AUTH','hospital_user','delete','Archive (delete) hospital user accounts','ACTIVE',NOW(),NOW(),0),
('10000000-0000-0000-0021-000000000003','hospital.user.password.reset','AUTH','hospital_user_password','reset','Set or reset hospital user passwords','ACTIVE',NOW(),NOW(),0),
('10000000-0000-0000-0021-000000000004','auth.role.update','AUTH','role','update','Edit roles','ACTIVE',NOW(),NOW(),0),
('10000000-0000-0000-0021-000000000005','auth.role.delete','AUTH','role','delete','Archive (delete) roles','ACTIVE',NOW(),NOW(),0),
('10000000-0000-0000-0021-000000000006','auth.role.revoke','AUTH','role_assignment','revoke','Remove roles from users','ACTIVE',NOW(),NOW(),0)
ON CONFLICT(code) DO NOTHING;

-- Hospital user administration follows the existing hospital.* grants.
INSERT INTO auth_role_permissions(id, role_id, permission_id, effect, status, created_at, updated_at, version)
SELECT gen_random_uuid(), r.id, p.id, 'ALLOW', 'ACTIVE', NOW(), NOW(), 0
FROM auth_roles r CROSS JOIN auth_permissions p
WHERE r.code IN ('HOSPITAL_SUPER_ADMIN', 'PLATFORM_ADMIN')
  AND p.code IN ('hospital.user.update', 'hospital.user.delete', 'hospital.user.password.reset')
ON CONFLICT(role_id, permission_id) DO NOTHING;

-- Role administration goes to every role that can already create roles / assign roles.
INSERT INTO auth_role_permissions(id, role_id, permission_id, effect, status, created_at, updated_at, version)
SELECT DISTINCT gen_random_uuid(), rp.role_id, p.id, 'ALLOW', 'ACTIVE', NOW(), NOW(), 0
FROM auth_role_permissions rp
JOIN auth_permissions existing ON existing.id = rp.permission_id AND existing.code = 'auth.role.create'
CROSS JOIN auth_permissions p
WHERE p.code IN ('auth.role.update', 'auth.role.delete')
ON CONFLICT(role_id, permission_id) DO NOTHING;

INSERT INTO auth_role_permissions(id, role_id, permission_id, effect, status, created_at, updated_at, version)
SELECT DISTINCT gen_random_uuid(), rp.role_id, p.id, 'ALLOW', 'ACTIVE', NOW(), NOW(), 0
FROM auth_role_permissions rp
JOIN auth_permissions existing ON existing.id = rp.permission_id
     AND existing.code IN ('auth.role.assign', 'auth.role.assign.scoped')
CROSS JOIN auth_permissions p
WHERE p.code = 'auth.role.revoke'
ON CONFLICT(role_id, permission_id) DO NOTHING;
