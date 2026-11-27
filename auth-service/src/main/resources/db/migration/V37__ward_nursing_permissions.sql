-- Phase 21: ward-based, shift-aware nursing. Four codes and one role:
--   nursing.coverage.manage   - schedule nursing shifts and ward coverage, see ward staffing.
--                               Default: holders of admission.ward.manage (hospital administration) and SENIOR_NURSE.
--   nursing.supervise         - with senior / supervisor coverage, see the queues of every covered ward (or the whole
--                               hospital for hospital-wide cover) and the staffing overview. Read only: giving care still
--                               needs the care permissions. Default: SENIOR_NURSE.
--   nursing.wristband.manage  - issue, print, replace and revoke admission wristbands.
--                               Default: holders of admission.admit (front office) and NURSE.
--   nursing.coverage.exempt   - act on inpatients of any ward without being on the nursing roster (physicians, rapid
--                               response). Default: holders of treatment.encounter.manage (doctors).
--   Role SENIOR_NURSE         - everything a NURSE has, plus nursing.supervise and nursing.coverage.manage.
-- Hospital administrators get roster management only; they do not get medication administration or prescribing.
-- Same pattern as V34: catalogue row, default grants copied from a source code, restrictions copied, delegation.

CREATE TEMP TABLE tmp_v37(code varchar(160), module_code varchar(80), resource_code varchar(80), action_code varchar(80),
                          submodule_code varchar(80), submodule_name varchar(150), display_name varchar(200),
                          description varchar(1000), category varchar(20), display_order int, source_code varchar(160)) ON COMMIT DROP;
INSERT INTO tmp_v37 VALUES
  ('nursing.coverage.manage', 'ADMISSION', 'nursing-coverage', 'manage', 'NURSING', 'Nursing',
   'Manage nursing roster', 'Schedule nursing shifts, ward coverage, substitutions and supervisor cover, and see ward staffing.',
   'MANAGE', 1171, 'admission.ward.manage'),
  ('nursing.supervise', 'ADMISSION', 'nursing', 'supervise', 'NURSING', 'Nursing',
   'Supervise ward nursing', 'With senior or supervisor cover, see the nursing queues of the covered wards (or the whole hospital) and the staffing overview. Does not by itself allow giving care.',
   'VIEW', 1172, NULL),
  ('nursing.wristband.manage', 'ADMISSION', 'wristband', 'manage', 'NURSING', 'Nursing',
   'Manage patient wristbands', 'Issue, print, reprint, replace and revoke admission wristbands.',
   'MANAGE', 1173, 'admission.admit'),
  ('nursing.coverage.exempt', 'ADMISSION', 'nursing-coverage', 'exempt', 'NURSING', 'Nursing',
   'Act without nursing roster', 'Record inpatient care on any ward of the hospital without being on the nursing roster (physicians, rapid response).',
   'MANAGE', 1174, 'treatment.encounter.manage');

INSERT INTO auth_permissions (id, code, module_code, resource_code, action_code, description, status,
                              created_at, updated_at, version)
SELECT gen_random_uuid(), c.code, c.module_code, c.resource_code, c.action_code, c.description, 'ACTIVE', NOW(), NOW(), 0
FROM tmp_v37 c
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
FROM tmp_v37 c
WHERE p.code = c.code;

-- Platform-default grants: holders of the source code.
INSERT INTO auth_role_permissions (id, role_id, permission_id, effect, status, created_at, updated_at, version)
SELECT gen_random_uuid(), rp.role_id, np.id, 'ALLOW', 'ACTIVE', NOW(), NOW(), 0
FROM tmp_v37 c
JOIN auth_permissions sp ON sp.code = c.source_code
JOIN auth_role_permissions rp ON rp.permission_id = sp.id AND rp.status = 'ACTIVE' AND rp.effect = 'ALLOW'
JOIN auth_permissions np ON np.code = c.code
WHERE NOT EXISTS (SELECT 1 FROM auth_role_permissions x WHERE x.role_id = rp.role_id AND x.permission_id = np.id);

-- Nurses re-print and replace damaged bands at the bedside.
INSERT INTO auth_role_permissions (id, role_id, permission_id, effect, status, created_at, updated_at, version)
SELECT gen_random_uuid(), r.id, p.id, 'ALLOW', 'ACTIVE', NOW(), NOW(), 0
FROM auth_roles r JOIN auth_permissions p ON p.code = 'nursing.wristband.manage'
WHERE r.code = 'NURSE'
  AND NOT EXISTS (SELECT 1 FROM auth_role_permissions x WHERE x.role_id = r.id AND x.permission_id = p.id);

-- Senior nurse / ward in-charge: a platform role, assignable at hospital level.
INSERT INTO auth_roles (id, code, name, description, system_defined, status, created_at, updated_at, version)
SELECT gen_random_uuid(), 'SENIOR_NURSE', 'Senior nurse / nursing supervisor',
       'Ward in-charge or nursing supervisor: nurse permissions, plus supervisory views of covered wards and nursing roster management.',
       TRUE, 'ACTIVE', NOW(), NOW(), 0
WHERE NOT EXISTS (SELECT 1 FROM auth_roles WHERE code = 'SENIOR_NURSE');

INSERT INTO auth_role_permissions (id, role_id, permission_id, effect, status, created_at, updated_at, version)
SELECT gen_random_uuid(), s.id, rp.permission_id, 'ALLOW', 'ACTIVE', NOW(), NOW(), 0
FROM auth_roles s
JOIN auth_roles n ON n.code = 'NURSE'
JOIN auth_role_permissions rp ON rp.role_id = n.id AND rp.status = 'ACTIVE' AND rp.effect = 'ALLOW'
WHERE s.code = 'SENIOR_NURSE'
  AND NOT EXISTS (SELECT 1 FROM auth_role_permissions x WHERE x.role_id = s.id AND x.permission_id = rp.permission_id);

INSERT INTO auth_role_permissions (id, role_id, permission_id, effect, status, created_at, updated_at, version)
SELECT gen_random_uuid(), s.id, p.id, 'ALLOW', 'ACTIVE', NOW(), NOW(), 0
FROM auth_roles s JOIN auth_permissions p ON p.code IN ('nursing.supervise', 'nursing.coverage.manage')
WHERE s.code = 'SENIOR_NURSE'
  AND NOT EXISTS (SELECT 1 FROM auth_role_permissions x WHERE x.role_id = s.id AND x.permission_id = p.id);

-- Organisation / hospital restrictions of the source code also restrict the new code.
INSERT INTO auth_role_permission_overrides (id, tenant_id, hospital_id, role_id, permission_id, decision, reason,
                                            created_at, updated_at)
SELECT gen_random_uuid(), o.tenant_id, o.hospital_id, o.role_id, np.id, 'DENY',
       'Copied from the restriction of ' || c.source_code || ' (V37)', NOW(), NOW()
FROM tmp_v37 c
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
FROM tmp_v37 c
JOIN auth_permissions p ON p.code = c.code
CROSS JOIN (VALUES ('TENANT'), ('HOSPITAL')) AS t(target)
WHERE NOT EXISTS (SELECT 1 FROM auth_permission_delegation_rules d
                  WHERE d.permission_id = p.id AND d.tenant_id IS NULL AND d.target_scope = t.target);
