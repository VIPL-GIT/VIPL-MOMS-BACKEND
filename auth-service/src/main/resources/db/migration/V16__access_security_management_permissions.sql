-- Complete network/device access-security administration permissions.
-- Existing create/register/update permissions are retained for compatibility.

INSERT INTO auth_permissions
(id, code, module_code, resource_code, action_code, description, status,
 created_at, updated_at, version)
VALUES
(gen_random_uuid(), 'auth.network.read', 'AUTH', 'allowed_network', 'read',
 'Read approved network records inside authorized scope', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'auth.network.update', 'AUTH', 'allowed_network', 'update',
 'Activate, disable or expire approved networks inside authorized scope', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'auth.device.read', 'AUTH', 'registered_device', 'read',
 'Read registered devices inside authorized scope', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'auth.device.update', 'AUTH', 'registered_device', 'update',
 'Approve, suspend, revoke or expire registered devices inside authorized scope', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'auth.access-policy.read', 'AUTH', 'access_policy', 'read',
 'Read staff network/device access policies inside authorized scope', 'ACTIVE', NOW(), NOW(), 0)
ON CONFLICT (code) DO NOTHING;

-- Platform, tenant and hospital administrators can manage access security, but
-- runtime service code still restricts each operation to JWT tenant/hospital scope.
INSERT INTO auth_role_permissions
(id, role_id, permission_id, effect, status, created_at, updated_at, version)
SELECT gen_random_uuid(), r.id, p.id, 'ALLOW', 'ACTIVE', NOW(), NOW(), 0
FROM auth_roles r
CROSS JOIN auth_permissions p
WHERE r.code IN ('PLATFORM_ADMIN', 'TENANT_SUPER_ADMIN', 'HOSPITAL_ADMIN', 'HOSPITAL_SUPER_ADMIN')
  AND p.code IN (
    'auth.network.read',
    'auth.network.create',
    'auth.network.update',
    'auth.device.read',
    'auth.device.register',
    'auth.device.update',
    'auth.access-policy.read',
    'auth.access-policy.update'
  )
ON CONFLICT (role_id, permission_id) DO NOTHING;
