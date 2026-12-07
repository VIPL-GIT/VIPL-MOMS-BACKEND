-- 4 Dec 2026: organisation subscriptions and hospital licences (tenant-service V4). Same pattern as V45/V49.
--
--   licensing.read             View subscriptions and licences        PLATFORM, protected  <- tenant.subscription.manage
--   licensing.manage           Manage subscriptions and licences      PLATFORM, protected  <- tenant.subscription.manage
--   tenant.license.request     Request licences and renewals          TENANT               <- tenant.subscription.read
--   hospital.license.release   Release the licence of a closed hospital  TENANT            <- hospital.create
-- Organisation administrators keep tenant.subscription.read to see their own subscription; they can never change
-- purchased quantities, prices or dates (those need licensing.manage).

CREATE TEMP TABLE tmp_v50(code varchar(160), module_code varchar(80), resource_code varchar(80), action_code varchar(80),
                          submodule_code varchar(80), submodule_name varchar(150), display_name varchar(200),
                          description varchar(1000), category varchar(20), display_order int, source_code varchar(160),
                          scope_type varchar(20), protected_permission boolean) ON COMMIT DROP;
INSERT INTO tmp_v50 VALUES
  ('licensing.read', 'PLATFORM', 'licensing', 'read', 'LICENSING', 'Licensing', 'View subscriptions and licences',
   'See all organisations'' subscriptions, hospital licences, payments, requests and licensing reports.', 'VIEW', 1, 'tenant.subscription.manage', 'PLATFORM', TRUE),
  ('licensing.manage', 'PLATFORM', 'licensing', 'manage', 'LICENSING', 'Licensing', 'Manage subscriptions and licences',
   'Create plans, assign subscriptions, change licence quantities, renew, suspend, record payments and decide licence requests.', 'MANAGE', 2, 'tenant.subscription.manage', 'PLATFORM', TRUE),
  ('tenant.license.request', 'TENANT', 'license', 'request', 'ORGANISATION', 'Organisation', 'Request licences and renewals',
   'Ask the service provider for more hospital licences, a renewal or an upgrade.', 'MANAGE', 3, 'tenant.subscription.read', 'TENANT', FALSE),
  ('hospital.license.release', 'HOSPITAL', 'license', 'release', 'HOSPITAL_PROFILE', 'Hospital profile', 'Release the licence of a closed hospital',
   'Give back the hospital licence of a closed or archived hospital so another hospital can use it. The hospital''s records are kept.', 'MANAGE', 4, 'hospital.create', 'TENANT', FALSE);

INSERT INTO auth_permissions (id, code, module_code, resource_code, action_code, description, status,
                              created_at, updated_at, version)
SELECT gen_random_uuid(), c.code, c.module_code, c.resource_code, c.action_code, c.description, 'ACTIVE', NOW(), NOW(), 0
FROM (SELECT DISTINCT ON (code) * FROM tmp_v50 ORDER BY code, display_order) c
WHERE NOT EXISTS (SELECT 1 FROM auth_permissions p WHERE p.code = c.code);

UPDATE auth_permissions p
SET display_name         = c.display_name,
    description          = c.description,
    submodule_code       = c.submodule_code,
    submodule_name       = c.submodule_name,
    scope_type           = c.scope_type,
    protected_permission = c.protected_permission,
    category             = c.category,
    display_order        = c.display_order,
    updated_at           = NOW()
FROM (SELECT DISTINCT ON (code) * FROM tmp_v50 ORDER BY code, display_order) c
WHERE p.code = c.code;

-- Platform-default grants: holders of the manage code.
INSERT INTO auth_role_permissions (id, role_id, permission_id, effect, status, created_at, updated_at, version)
SELECT gen_random_uuid(), g.role_id, g.permission_id, 'ALLOW', 'ACTIVE', NOW(), NOW(), 0
FROM (SELECT DISTINCT rp.role_id, np.id AS permission_id
      FROM tmp_v50 c
      JOIN auth_permissions sp ON sp.code = c.source_code
      JOIN auth_role_permissions rp ON rp.permission_id = sp.id AND rp.status = 'ACTIVE' AND rp.effect = 'ALLOW'
      JOIN auth_permissions np ON np.code = c.code
) g
WHERE NOT EXISTS (SELECT 1 FROM auth_role_permissions x WHERE x.role_id = g.role_id AND x.permission_id = g.permission_id);

-- Organisation / hospital restrictions of the manage code also restrict the new code.
INSERT INTO auth_role_permission_overrides (id, tenant_id, hospital_id, role_id, permission_id, decision, reason,
                                            created_at, updated_at)
SELECT gen_random_uuid(), o.tenant_id, o.hospital_id, o.role_id, o.permission_id, 'DENY', o.reason, NOW(), NOW()
FROM (SELECT DISTINCT ON (o.tenant_id, o.hospital_id, o.role_id, np.id) o.tenant_id, o.hospital_id, o.role_id, np.id AS permission_id,
             'Copied from the restriction of ' || c.source_code || ' (V50)' AS reason
      FROM tmp_v50 c
      JOIN auth_permissions sp ON sp.code = c.source_code
      JOIN auth_role_permission_overrides o ON o.permission_id = sp.id AND o.decision = 'DENY'
      JOIN auth_permissions np ON np.code = c.code
      ORDER BY o.tenant_id, o.hospital_id, o.role_id, np.id) o
WHERE NOT EXISTS (SELECT 1 FROM auth_role_permission_overrides x
                  WHERE x.permission_id = o.permission_id AND x.tenant_id = o.tenant_id
                    AND x.hospital_id IS NOT DISTINCT FROM o.hospital_id
                    AND x.role_id IS NOT DISTINCT FROM o.role_id);

-- Default delegation, same rule as V29: hospital-scope, non-protected -> grant and deny delegable.
INSERT INTO auth_permission_delegation_rules (id, permission_id, tenant_id, target_scope, allow_grant, allow_deny,
                                              active, created_at, updated_at, version)
SELECT gen_random_uuid(), p.id, NULL, t.target, TRUE, TRUE, TRUE, NOW(), NOW(), 0
FROM (SELECT DISTINCT code FROM tmp_v50 WHERE NOT protected_permission) c
JOIN auth_permissions p ON p.code = c.code
CROSS JOIN (VALUES ('TENANT'), ('HOSPITAL')) AS t(target)
WHERE NOT EXISTS (SELECT 1 FROM auth_permission_delegation_rules d
                  WHERE d.permission_id = p.id AND d.tenant_id IS NULL AND d.target_scope = t.target);
