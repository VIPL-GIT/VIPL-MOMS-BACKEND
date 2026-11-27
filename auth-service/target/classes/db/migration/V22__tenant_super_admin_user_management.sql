-- Tenant Super Admins (created by the Prime Super Admin) manage the users of their whole tenant.
INSERT INTO auth_role_permissions(id, role_id, permission_id, effect, status, created_at, updated_at, version)
SELECT gen_random_uuid(), r.id, p.id, 'ALLOW', 'ACTIVE', NOW(), NOW(), 0
FROM auth_roles r CROSS JOIN auth_permissions p
WHERE r.code = 'TENANT_SUPER_ADMIN'
  AND p.code IN ('hospital.user.update', 'hospital.user.delete', 'hospital.user.password.reset',
                 'hospital.audit.read', 'auth.role.revoke', 'auth.role.view')
ON CONFLICT (role_id, permission_id) DO NOTHING;
