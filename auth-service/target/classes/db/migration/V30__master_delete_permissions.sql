-- Phase 9: permanent deletion of unused hospital masters (laboratory tests and parameters, imaging examinations,
-- wards, pharmacy stores). Deletion is a separate, high-risk code so it can be granted or denied on its own.
-- Every role that holds the corresponding *.manage code receives the delete code, and every organisation or
-- hospital DENY of the manage code is copied, so nobody gains or loses effective access on upgrade.
-- Recorded in tools/rbac/permission_catalogue.py (ADDED_LATER, V30). V28 is not changed.

CREATE TEMP TABLE tmp_v30(code varchar(160), module_code varchar(80), resource_code varchar(80), action_code varchar(80),
                          submodule_code varchar(80), submodule_name varchar(150), display_name varchar(200),
                          description varchar(1000), display_order int, source_code varchar(160)) ON COMMIT DROP;
INSERT INTO tmp_v30 VALUES
  ('laboratory.master.delete', 'LABORATORY', 'master', 'delete', 'LAB_MASTERS', 'Test catalogue',
   'Delete unused laboratory tests', 'Permanently delete laboratory tests and parameters that are inactive and have never been ordered or resulted. Used records can only be deactivated.',
   3365, 'laboratory.master.manage'),
  ('radiology.master.delete', 'RADIOLOGY', 'master', 'delete', 'IMAGING_MASTERS', 'Examination catalogue',
   'Delete unused imaging examinations', 'Permanently delete imaging examinations that are inactive and have never been ordered. Used records can only be deactivated.',
   3425, 'radiology.master.manage'),
  ('admission.ward.delete', 'ADMISSION', 'ward', 'delete', 'WARDS', 'Ward configuration',
   'Delete unused wards', 'Permanently delete wards that are inactive, have no beds and have never had an admission. Used records can only be deactivated.',
   2945, 'admission.ward.manage'),
  ('pharmacy.store.delete', 'PHARMACY', 'store', 'delete', 'STORES', 'Pharmacy stores',
   'Delete unused pharmacy stores', 'Permanently delete pharmacy stores that are inactive and have never held stock, a reorder policy or a dispensation. Used records can only be deactivated.',
   3125, 'pharmacy.store.manage');

INSERT INTO auth_permissions (id, code, module_code, resource_code, action_code, description, status,
                              created_at, updated_at, version)
SELECT gen_random_uuid(), c.code, c.module_code, c.resource_code, c.action_code, c.description, 'ACTIVE', NOW(), NOW(), 0
FROM tmp_v30 c
WHERE NOT EXISTS (SELECT 1 FROM auth_permissions p WHERE p.code = c.code);

UPDATE auth_permissions p
SET display_name         = c.display_name,
    description          = c.description,
    submodule_code       = c.submodule_code,
    submodule_name       = c.submodule_name,
    scope_type           = 'HOSPITAL',
    protected_permission = FALSE,
    category             = 'DELETE',
    display_order        = c.display_order,
    updated_at           = NOW()
FROM tmp_v30 c
WHERE p.code = c.code;

-- Platform-default grants: holders of the manage code.
INSERT INTO auth_role_permissions (id, role_id, permission_id, effect, status, created_at, updated_at, version)
SELECT gen_random_uuid(), rp.role_id, np.id, 'ALLOW', 'ACTIVE', NOW(), NOW(), 0
FROM tmp_v30 c
JOIN auth_permissions sp ON sp.code = c.source_code
JOIN auth_role_permissions rp ON rp.permission_id = sp.id AND rp.status = 'ACTIVE' AND rp.effect = 'ALLOW'
JOIN auth_permissions np ON np.code = c.code
WHERE NOT EXISTS (SELECT 1 FROM auth_role_permissions x WHERE x.role_id = rp.role_id AND x.permission_id = np.id);

-- Organisation / hospital restrictions of the manage code also restrict the delete code.
INSERT INTO auth_role_permission_overrides (id, tenant_id, hospital_id, role_id, permission_id, decision, reason,
                                            created_at, updated_at)
SELECT gen_random_uuid(), o.tenant_id, o.hospital_id, o.role_id, np.id, 'DENY',
       'Copied from the restriction of ' || c.source_code || ' (V30)', NOW(), NOW()
FROM tmp_v30 c
JOIN auth_permissions sp ON sp.code = c.source_code
JOIN auth_role_permission_overrides o ON o.permission_id = sp.id AND o.decision = 'DENY'
JOIN auth_permissions np ON np.code = c.code
WHERE NOT EXISTS (SELECT 1 FROM auth_role_permission_overrides x
                  WHERE x.permission_id = np.id AND x.tenant_id = o.tenant_id
                    AND x.hospital_id IS NOT DISTINCT FROM o.hospital_id
                    AND x.role_id IS NOT DISTINCT FROM o.role_id);

-- Default delegation, same rule as V29: hospital-scope, non-protected -> grant and deny delegable.
INSERT INTO auth_permission_delegation_rules (id, permission_id, tenant_id, target_scope, allow_grant, allow_deny,
                                              active, created_at, updated_at, version)
SELECT gen_random_uuid(), p.id, NULL, t.target, TRUE, TRUE, TRUE, NOW(), NOW(), 0
FROM tmp_v30 c
JOIN auth_permissions p ON p.code = c.code
CROSS JOIN (VALUES ('TENANT'), ('HOSPITAL')) AS t(target)
WHERE NOT EXISTS (SELECT 1 FROM auth_permission_delegation_rules d
                  WHERE d.permission_id = p.id AND d.tenant_id IS NULL AND d.target_scope = t.target);
