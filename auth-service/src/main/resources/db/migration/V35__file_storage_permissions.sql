-- Phase 16: central file & media storage. New codes (uploading a photo or document reuses the code that edits the
-- owning record, e.g. healthcare.consumer.update, so no per-file codes are added):
--   files.storage.view               - see storage health and counts (platform administrators also see the location)
--   files.settings.platform.manage   - set the platform upload rules and the ceilings everyone else must stay within
--   files.settings.tenant.manage     - set stricter upload rules for one organisation
--   files.settings.hospital.manage   - set stricter upload rules for one hospital
-- Grants follow the access-policy pattern of V28: platform admin all; tenant super admin tenant + hospital;
-- hospital super admin hospital.

CREATE TEMP TABLE tmp_v35(code varchar(160), resource_code varchar(80), action_code varchar(80), display_name varchar(200),
                          description varchar(1000), scope_type varchar(20), protected boolean, category varchar(20),
                          display_order int) ON COMMIT DROP;
INSERT INTO tmp_v35 VALUES
  ('files.storage.view', 'files', 'view', 'View file storage health',
   'See how many files are stored, storage health and upload failures.', 'TENANT', FALSE, 'VIEW', 9010),
  ('files.settings.platform.manage', 'files_settings', 'platform', 'Manage platform upload rules',
   'Set the platform upload limits and allowed file types that every organisation and hospital stays within.', 'PLATFORM', TRUE, 'MANAGE', 9011),
  ('files.settings.tenant.manage', 'files_settings', 'tenant', 'Manage organisation upload rules',
   'Set stricter upload limits or file types for one organisation, within the platform rules.', 'TENANT', FALSE, 'MANAGE', 9012),
  ('files.settings.hospital.manage', 'files_settings', 'hospital', 'Manage hospital upload rules',
   'Set stricter upload limits or file types for one hospital, within the organisation rules.', 'HOSPITAL', FALSE, 'MANAGE', 9013);

INSERT INTO auth_permissions (id, code, module_code, resource_code, action_code, description, status,
                              created_at, updated_at, version)
SELECT gen_random_uuid(), c.code, 'PLATFORM', c.resource_code, c.action_code, c.description, 'ACTIVE', NOW(), NOW(), 0
FROM tmp_v35 c
WHERE NOT EXISTS (SELECT 1 FROM auth_permissions p WHERE p.code = c.code);

UPDATE auth_permissions p
SET display_name         = c.display_name,
    description          = c.description,
    submodule_code       = 'FILES',
    submodule_name       = 'File & media management',
    scope_type           = c.scope_type,
    protected_permission = c.protected,
    category             = c.category,
    display_order        = c.display_order,
    updated_at           = NOW()
FROM tmp_v35 c
WHERE p.code = c.code;

INSERT INTO auth_role_permissions (id, role_id, permission_id, effect, status, created_at, updated_at, version)
SELECT gen_random_uuid(), r.id, p.id, 'ALLOW', 'ACTIVE', NOW(), NOW(), 0
FROM (VALUES
        ('PLATFORM_ADMIN', 'files.storage.view'), ('PLATFORM_ADMIN', 'files.settings.platform.manage'),
        ('PLATFORM_ADMIN', 'files.settings.tenant.manage'), ('PLATFORM_ADMIN', 'files.settings.hospital.manage'),
        ('TENANT_SUPER_ADMIN', 'files.storage.view'), ('TENANT_SUPER_ADMIN', 'files.settings.tenant.manage'),
        ('TENANT_SUPER_ADMIN', 'files.settings.hospital.manage'),
        ('HOSPITAL_SUPER_ADMIN', 'files.storage.view'), ('HOSPITAL_SUPER_ADMIN', 'files.settings.hospital.manage'),
        ('HOSPITAL_ADMIN', 'files.settings.hospital.manage')) AS g(role_code, permission_code)
JOIN auth_roles r ON r.code = g.role_code
JOIN auth_permissions p ON p.code = g.permission_code
WHERE NOT EXISTS (SELECT 1 FROM auth_role_permissions x WHERE x.role_id = r.id AND x.permission_id = p.id);

-- Delegation: tenant- and hospital-level codes may be granted or denied below the platform (V29 rule).
INSERT INTO auth_permission_delegation_rules (id, permission_id, tenant_id, target_scope, allow_grant, allow_deny,
                                              active, created_at, updated_at, version)
SELECT gen_random_uuid(), p.id, NULL, t.target, TRUE, TRUE, TRUE, NOW(), NOW(), 0
FROM tmp_v35 c
JOIN auth_permissions p ON p.code = c.code
CROSS JOIN (VALUES ('TENANT'), ('HOSPITAL')) AS t(target)
WHERE c.scope_type IN ('TENANT', 'HOSPITAL')
  AND (t.target = 'TENANT' OR c.scope_type = 'HOSPITAL')
  AND NOT EXISTS (SELECT 1 FROM auth_permission_delegation_rules d
                  WHERE d.permission_id = p.id AND d.tenant_id IS NULL AND d.target_scope = t.target);
