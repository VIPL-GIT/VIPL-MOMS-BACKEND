-- Multi-tenant and hospital-branch RBAC catalog.
-- PUBLIC_USER / HEALTHCARE_USER_CONSUMER grants are intentionally unchanged.

INSERT INTO auth_roles
(id, code, name, description, system_defined, status, created_at, updated_at, version)
VALUES
('00000000-0000-0000-0000-000000000005', 'TENANT_SUPER_ADMIN',
 'Tenant Super Administrator',
 'Manages one healthcare organization and creates hospitals inside that tenant',
 TRUE, 'ACTIVE', NOW(), NOW(), 0),
('00000000-0000-0000-0000-000000000006', 'HOSPITAL_ADMIN',
 'Hospital Administrator',
 'Manages the internal operations of one assigned hospital; cannot create branches',
 TRUE, 'ACTIVE', NOW(), NOW(), 0)
ON CONFLICT (code) DO NOTHING;

INSERT INTO auth_permissions
(id, code, module_code, resource_code, action_code, description, status,
 created_at, updated_at, version)
VALUES
(gen_random_uuid(), 'tenant.create', 'TENANT', 'tenant', 'create',
 'Create healthcare tenants', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'tenant.read', 'TENANT', 'tenant', 'read',
 'Read authorized tenant information', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'tenant.update', 'TENANT', 'tenant', 'update',
 'Update authorized tenant information', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'tenant.status.update', 'TENANT', 'tenant_status', 'update',
 'Change tenant lifecycle status', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'tenant.configuration.manage', 'TENANT', 'configuration', 'manage',
 'Manage tenant configuration and branding', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'tenant.subscription.read', 'TENANT', 'subscription', 'read',
 'Read tenant subscription', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'tenant.subscription.manage', 'TENANT', 'subscription', 'manage',
 'Manage tenant subscription', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'tenant.history.read', 'TENANT', 'history', 'read',
 'Read tenant status history', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'tenant.audit.read', 'TENANT', 'audit', 'read',
 'Read tenant audit history', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'hospital.create', 'HOSPITAL', 'hospital', 'create',
 'Create a hospital branch inside an authorized tenant', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'hospital.read', 'HOSPITAL', 'hospital', 'read',
 'Read authorized hospital information', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'hospital.update', 'HOSPITAL', 'hospital', 'update',
 'Update authorized hospital master information', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'hospital.status.update', 'HOSPITAL', 'hospital_status', 'update',
 'Change hospital lifecycle status', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'hospital.archive', 'HOSPITAL', 'hospital', 'archive',
 'Archive a hospital branch', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'hospital.internal.manage', 'HOSPITAL', 'facility', 'manage',
 'Manage campus, building, floor, room, bed and service-location records',
 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'hospital.history.read', 'HOSPITAL', 'history', 'read',
 'Read hospital status history', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'hospital.audit.read', 'HOSPITAL', 'audit', 'read',
 'Read hospital audit history', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'auth.role.assign.scoped', 'AUTH', 'user_role', 'assign_scoped',
 'Assign approved roles within the authenticated tenant scope',
 'ACTIVE', NOW(), NOW(), 0)
ON CONFLICT (code) DO NOTHING;

INSERT INTO auth_role_permissions
(id, role_id, permission_id, effect, status, created_at, updated_at, version)
SELECT gen_random_uuid(), r.id, p.id, 'ALLOW', 'ACTIVE', NOW(), NOW(), 0
FROM auth_roles r CROSS JOIN auth_permissions p
WHERE r.code = 'PLATFORM_ADMIN'
  AND (p.code LIKE 'tenant.%' OR p.code LIKE 'hospital.%'
       OR p.code = 'auth.role.assign.scoped')
ON CONFLICT (role_id, permission_id) DO NOTHING;

INSERT INTO auth_role_permissions
(id, role_id, permission_id, effect, status, created_at, updated_at, version)
SELECT gen_random_uuid(), r.id, p.id, 'ALLOW', 'ACTIVE', NOW(), NOW(), 0
FROM auth_roles r CROSS JOIN auth_permissions p
WHERE r.code = 'TENANT_SUPER_ADMIN'
  AND p.code IN (
    'tenant.read', 'tenant.update', 'tenant.status.update',
    'tenant.configuration.manage', 'tenant.subscription.read',
    'tenant.history.read', 'tenant.audit.read',
    'hospital.create', 'hospital.read', 'hospital.update',
    'hospital.status.update', 'hospital.internal.manage',
    'hospital.history.read', 'hospital.audit.read',
    'auth.role.assign.scoped', 'auth.staff-user.create',
    'hospital.user.read', 'hospital.user.create', 'hospital.user.block',
    'hospital.user.unblock', 'hospital.user.suspend',
    'hospital.user.contact.change', 'hospital.user.session.revoke',
    'notification.hospital.read', 'notification.hospital.send',
    'notification.hospital.retry',
    'user.session.read', 'user.session.revoke', 'user.contact.change',
    'notification.inbox.read', 'notification.inbox.update',
    'notification.preference.read', 'notification.preference.update')
ON CONFLICT (role_id, permission_id) DO NOTHING;

INSERT INTO auth_role_permissions
(id, role_id, permission_id, effect, status, created_at, updated_at, version)
SELECT gen_random_uuid(), r.id, p.id, 'ALLOW', 'ACTIVE', NOW(), NOW(), 0
FROM auth_roles r CROSS JOIN auth_permissions p
WHERE r.code IN ('HOSPITAL_ADMIN', 'HOSPITAL_SUPER_ADMIN')
  AND p.code IN (
    'tenant.read', 'hospital.read', 'hospital.internal.manage',
    'hospital.history.read', 'hospital.audit.read',
    'hospital.user.read', 'hospital.user.create', 'hospital.user.block',
    'hospital.user.unblock', 'hospital.user.suspend',
    'hospital.user.contact.change', 'hospital.user.session.revoke',
    'notification.hospital.read', 'notification.hospital.send',
    'notification.hospital.retry',
    'user.session.read', 'user.session.revoke', 'user.contact.change',
    'notification.inbox.read', 'notification.inbox.update',
    'notification.preference.read', 'notification.preference.update')
ON CONFLICT (role_id, permission_id) DO NOTHING;
