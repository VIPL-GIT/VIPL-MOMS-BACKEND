-- Report verification setting: whether lab results, imaging reports and procedure/ECG reports need a second
-- person to verify them, chosen per hospital. Same source-code pattern as V39-V45.
--
--   hospital.report-verification.manage   Choose single or two-person report verification   <- files.settings.hospital.manage
--
-- The hospital's administrators already holding hospital settings get it; the medical superintendent too, because
-- this is a clinical-governance decision. Verifying itself still needs laboratory.result.verify,
-- radiology.report.verify or the procedure verify permission (unchanged).

CREATE TEMP TABLE tmp_v46(code varchar(160), module_code varchar(80), resource_code varchar(80), action_code varchar(80),
                          submodule_code varchar(80), submodule_name varchar(150), display_name varchar(200),
                          description varchar(1000), category varchar(20), display_order int, source_code varchar(160)) ON COMMIT DROP;
INSERT INTO tmp_v46 VALUES
  ('hospital.report-verification.manage', 'HOSPITAL', 'report-verification', 'manage', 'CLINICAL_SETTINGS', 'Clinical settings',
   'Choose report verification (one or two people)',
   'Decide per hospital whether lab results, imaging reports and procedure/ECG reports must be verified by a second person, or may be verified by the person who entered them.',
   'MANAGE', 375, 'files.settings.hospital.manage');

INSERT INTO auth_permissions (id, code, module_code, resource_code, action_code, description, status,
                              created_at, updated_at, version)
SELECT gen_random_uuid(), c.code, c.module_code, c.resource_code, c.action_code, c.description, 'ACTIVE', NOW(), NOW(), 0
FROM (SELECT DISTINCT ON (code) * FROM tmp_v46 ORDER BY code, display_order) c
WHERE NOT EXISTS (SELECT 1 FROM auth_permissions p WHERE p.code = c.code);

UPDATE auth_permissions p
SET display_name         = c.display_name,
    description          = c.description,
    submodule_code       = c.submodule_code,
    submodule_name       = c.submodule_name,
    scope_type           = 'HOSPITAL',
    protected_permission = FALSE,
    category             = c.category,
    display_order        = c.display_order,
    updated_at           = NOW()
FROM (SELECT DISTINCT ON (code) * FROM tmp_v46 ORDER BY code, display_order) c
WHERE p.code = c.code;

-- Platform-default grants: holders of the manage code.
INSERT INTO auth_role_permissions (id, role_id, permission_id, effect, status, created_at, updated_at, version)
SELECT gen_random_uuid(), g.role_id, g.permission_id, 'ALLOW', 'ACTIVE', NOW(), NOW(), 0
FROM (SELECT DISTINCT rp.role_id, np.id AS permission_id
      FROM tmp_v46 c
      JOIN auth_permissions sp ON sp.code = c.source_code
      JOIN auth_role_permissions rp ON rp.permission_id = sp.id AND rp.status = 'ACTIVE' AND rp.effect = 'ALLOW'
      JOIN auth_permissions np ON np.code = c.code
) g
WHERE NOT EXISTS (SELECT 1 FROM auth_role_permissions x WHERE x.role_id = g.role_id AND x.permission_id = g.permission_id);

-- The medical superintendent decides clinical governance at the hospital.
INSERT INTO auth_role_permissions (id, role_id, permission_id, effect, status, created_at, updated_at, version)
SELECT gen_random_uuid(), r.id, p.id, 'ALLOW', 'ACTIVE', NOW(), NOW(), 0
FROM auth_roles r JOIN auth_permissions p ON p.code = 'hospital.report-verification.manage'
WHERE r.code = 'MEDICAL_SUPERINTENDENT'
  AND NOT EXISTS (SELECT 1 FROM auth_role_permissions x WHERE x.role_id = r.id AND x.permission_id = p.id);

-- Organisation / hospital restrictions of the manage code also restrict the new code.
INSERT INTO auth_role_permission_overrides (id, tenant_id, hospital_id, role_id, permission_id, decision, reason,
                                            created_at, updated_at)
SELECT gen_random_uuid(), o.tenant_id, o.hospital_id, o.role_id, o.permission_id, 'DENY', o.reason, NOW(), NOW()
FROM (SELECT DISTINCT ON (o.tenant_id, o.hospital_id, o.role_id, np.id) o.tenant_id, o.hospital_id, o.role_id, np.id AS permission_id,
             'Copied from the restriction of ' || c.source_code || ' (V46)' AS reason
      FROM tmp_v46 c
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
FROM (SELECT DISTINCT code FROM tmp_v46) c
JOIN auth_permissions p ON p.code = c.code
CROSS JOIN (VALUES ('TENANT'), ('HOSPITAL')) AS t(target)
WHERE NOT EXISTS (SELECT 1 FROM auth_permission_delegation_rules d
                  WHERE d.permission_id = p.id AND d.tenant_id IS NULL AND d.target_scope = t.target);
