-- Administration staff module-access CRUD permissions.
-- These permissions protect the Administration Service endpoints used to give
-- per-staff read/create/update/delete rights. Legacy *.manage authorities remain valid.

INSERT INTO auth_permissions
(id, code, module_code, resource_code, action_code, description, status, created_at, updated_at, version)
VALUES
(gen_random_uuid(), 'administration.staff.access.read',   'ADMINISTRATION', 'staff_access', 'read',   'Read staff module-access configuration',   'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'administration.staff.access.create', 'ADMINISTRATION', 'staff_access', 'create', 'Create a staff module-access grant',        'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'administration.staff.access.update', 'ADMINISTRATION', 'staff_access', 'update', 'Update a staff module-access grant',        'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'administration.staff.access.delete', 'ADMINISTRATION', 'staff_access', 'delete', 'Delete a staff module-access grant',        'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'administration.staff.access.manage', 'ADMINISTRATION', 'staff_access', 'manage', 'Manage all staff module-access grants',     'ACTIVE', NOW(), NOW(), 0)
ON CONFLICT (code) DO UPDATE SET
    module_code = EXCLUDED.module_code,
    resource_code = EXCLUDED.resource_code,
    action_code = EXCLUDED.action_code,
    description = EXCLUDED.description,
    status = 'ACTIVE',
    updated_at = NOW();

-- Hospital/platform administrators and HR can manage staff access inside the scope
-- enforced by Administration Service. Department administrators are deliberately
-- not auto-granted these permissions because current service scope is hospital-wide.
INSERT INTO auth_role_permissions
(id, role_id, permission_id, effect, status, created_at, updated_at, version)
SELECT gen_random_uuid(), r.id, p.id, 'ALLOW', 'ACTIVE', NOW(), NOW(), 0
FROM auth_roles r
CROSS JOIN auth_permissions p
WHERE r.code IN ('PLATFORM_ADMIN', 'HOSPITAL_SUPER_ADMIN', 'HOSPITAL_ADMIN', 'ADMINISTRATOR', 'HR')
  AND p.code IN (
      'administration.staff.access.read',
      'administration.staff.access.create',
      'administration.staff.access.update',
      'administration.staff.access.delete',
      'administration.staff.access.manage'
  )
ON CONFLICT (role_id, permission_id) DO UPDATE SET
    effect = 'ALLOW',
    status = 'ACTIVE',
    updated_at = NOW();
