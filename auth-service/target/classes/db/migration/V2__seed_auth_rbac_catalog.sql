-- Fixed system RBAC catalog. UUIDs are stable across environments.
INSERT INTO auth_roles
(id, code, name, description, system_defined, status, created_at, updated_at, version)
VALUES
('00000000-0000-0000-0000-000000000001', 'PLATFORM_ADMIN', 'Platform Administrator',
 'Full Auth Service administration role', TRUE, 'ACTIVE', NOW(), NOW(), 0),
('00000000-0000-0000-0000-000000000002', 'STAFF', 'Hospital Staff',
 'Base staff role; add business permissions through service-specific roles', TRUE, 'ACTIVE', NOW(), NOW(), 0),
('00000000-0000-0000-0000-000000000003', 'PUBLIC_USER', 'Public Healthcare User',
 'Base public healthcare user role', TRUE, 'ACTIVE', NOW(), NOW(), 0)
ON CONFLICT (code) DO NOTHING;

INSERT INTO auth_permissions
(id, code, module_code, resource_code, action_code, description, status, created_at, updated_at, version)
VALUES
('10000000-0000-0000-0000-000000000001','auth.user.create','AUTH','user','create','Create user accounts','ACTIVE',NOW(),NOW(),0),
('10000000-0000-0000-0000-000000000002','auth.user.view','AUTH','user','view','View user accounts','ACTIVE',NOW(),NOW(),0),
('10000000-0000-0000-0000-000000000003','auth.user.status.update','AUTH','user','status.update','Change account status','ACTIVE',NOW(),NOW(),0),
('10000000-0000-0000-0000-000000000004','auth.face.enroll','AUTH','face','enroll','Enroll face templates','ACTIVE',NOW(),NOW(),0),
('10000000-0000-0000-0000-000000000005','auth.face.view','AUTH','face','view','View face enrollment metadata','ACTIVE',NOW(),NOW(),0),
('10000000-0000-0000-0000-000000000006','auth.face.revoke','AUTH','face','revoke','Revoke face enrollment','ACTIVE',NOW(),NOW(),0),
('10000000-0000-0000-0000-000000000007','auth.role.create','AUTH','role','create','Create roles','ACTIVE',NOW(),NOW(),0),
('10000000-0000-0000-0000-000000000008','auth.role.view','AUTH','role','view','View roles','ACTIVE',NOW(),NOW(),0),
('10000000-0000-0000-0000-000000000009','auth.permission.create','AUTH','permission','create','Create permissions','ACTIVE',NOW(),NOW(),0),
('10000000-0000-0000-0000-000000000010','auth.permission.view','AUTH','permission','view','View permissions','ACTIVE',NOW(),NOW(),0),
('10000000-0000-0000-0000-000000000011','auth.role.permission.assign','AUTH','role_permission','assign','Assign permissions to roles','ACTIVE',NOW(),NOW(),0),
('10000000-0000-0000-0000-000000000012','auth.role.assign','AUTH','user_role','assign','Assign roles to users','ACTIVE',NOW(),NOW(),0),
('10000000-0000-0000-0000-000000000013','auth.network.create','AUTH','allowed_network','create','Register allowed hospital networks','ACTIVE',NOW(),NOW(),0),
('10000000-0000-0000-0000-000000000014','auth.device.register','AUTH','registered_device','register','Register approved devices','ACTIVE',NOW(),NOW(),0),
('10000000-0000-0000-0000-000000000015','auth.access-policy.update','AUTH','access_policy','update','Update user access policies','ACTIVE',NOW(),NOW(),0)
ON CONFLICT (code) DO NOTHING;

INSERT INTO auth_role_permissions
(id, role_id, permission_id, effect, status, created_at, updated_at, version)
SELECT
    ('20000000-0000-0000-0000-' || LPAD(ROW_NUMBER() OVER (ORDER BY id)::text, 12, '0'))::uuid,
    '00000000-0000-0000-0000-000000000001'::uuid,
    id,
    'ALLOW',
    'ACTIVE',
    NOW(),
    NOW(),
    0
FROM auth_permissions
WHERE code LIKE 'auth.%'
ON CONFLICT (role_id, permission_id) DO NOTHING;
