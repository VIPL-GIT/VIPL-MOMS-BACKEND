-- Phase 22: ABDM / ABHA integration. Eleven new codes; local patient search and viewing the ABHA linkage status
-- keep using healthcare.consumer.read (no duplicate code). Same pattern as V34 / V38: each new code is granted to
-- the roles that hold its source code, restrictions of the source code are copied, delegation as V29.
--
--   abdm.abha.verify              Verify a patient's ABHA with ABDM (OTP)                 <- healthcare.consumer.create (reception)
--   abdm.abha.link                Review, confirm and revoke an ABHA link on a patient    <- healthcare.consumer.update
--   abdm.abha.create              Start ABHA creation (mock only until ABDM approval)     <- healthcare.consumer.create
--   abdm.scan_share               Receive Scan & Share registrations                      <- healthcare.consumer.create
--   abdm.settings.manage          Settings -> ABDM / ABHA Integration                     <- integration.manage
--   abdm.external_records.request Request records from other providers (consent)          <- treatment.prescribe (doctors)
--   abdm.external_records.read    View external records under valid consent               <- treatment.prescribe
--   abdm.consent.manage           Withdraw / oversee consent requests                     <- integration.manage
--   abdm.hip.manage               Care contexts, linking, FHIR documents (HIP)            <- integration.manage
--   abdm.hiu.manage               HIU operations, including mock-mode simulations         <- integration.manage
--   abdm.audit.read               ABDM activity log                                       <- integration.read
-- No code gives national or cross-organisation patient-record access.

CREATE TEMP TABLE tmp_v39(code varchar(160), module_code varchar(80), resource_code varchar(80), action_code varchar(80),
                          submodule_code varchar(80), submodule_name varchar(150), display_name varchar(200),
                          description varchar(1000), category varchar(20), display_order int, source_code varchar(160)) ON COMMIT DROP;
INSERT INTO tmp_v39 VALUES
  ('abdm.abha.verify', 'INTEGRATION', 'abha', 'verify', 'ABDM', 'ABDM / ABHA',
   'Verify ABHA', 'Verify a patient''s ABHA number or address with ABDM using the code sent to the patient. Does not link it.',
   'STATUS', 2301, 'healthcare.consumer.create'),
  ('abdm.abha.link', 'INTEGRATION', 'abha', 'link', 'ABDM', 'ABDM / ABHA',
   'Link ABHA to patient', 'Review a verified ABHA against the patient record, confirm the link, or remove it. The UHID never changes.',
   'UPDATE', 2302, 'healthcare.consumer.update'),
  ('abdm.abha.create', 'INTEGRATION', 'abha', 'create', 'ABDM', 'ABDM / ABHA',
   'Start ABHA creation', 'Start creating an ABHA for a patient (available as a simulator only until ABDM approves enrolment).',
   'CREATE', 2303, 'healthcare.consumer.create'),
  ('abdm.scan_share', 'INTEGRATION', 'scan_share', 'receive', 'ABDM', 'ABDM / ABHA',
   'Receive Scan & Share', 'See profiles patients share by scanning the facility QR, and register or link them.',
   'STATUS', 2304, 'healthcare.consumer.create'),
  ('abdm.settings.manage', 'INTEGRATION', 'abdm_settings', 'manage', 'ABDM', 'ABDM / ABHA',
   'Manage ABDM settings', 'Choose the ABDM environment, facility IDs and features for the hospital, and test the connection. Credentials are never shown.',
   'UPDATE', 2305, 'integration.manage'),
  ('abdm.external_records.request', 'INTEGRATION', 'external_records', 'request', 'ABDM', 'ABDM / ABHA',
   'Request external records', 'Ask a patient, through ABDM, for consent to see their records from other providers.',
   'CREATE', 2306, 'treatment.prescribe'),
  ('abdm.external_records.read', 'INTEGRATION', 'external_records', 'read', 'ABDM', 'ABDM / ABHA',
   'View external records', 'View records from other providers while the patient''s consent is valid.',
   'VIEW', 2307, 'treatment.prescribe'),
  ('abdm.consent.manage', 'INTEGRATION', 'consent', 'manage', 'ABDM', 'ABDM / ABHA',
   'Manage consent requests', 'See and withdraw the hospital''s ABDM consent requests.',
   'UPDATE', 2308, 'integration.manage'),
  ('abdm.hip.manage', 'INTEGRATION', 'hip', 'manage', 'ABDM', 'ABDM / ABHA',
   'Operate HIP', 'List a patient''s shareable records (care contexts), link them to the ABHA and preview their FHIR documents.',
   'UPDATE', 2309, 'integration.manage'),
  ('abdm.hiu.manage', 'INTEGRATION', 'hiu', 'manage', 'ABDM', 'ABDM / ABHA',
   'Operate HIU', 'Run HIU operations: fetch permitted records, and in mock mode simulate patient decisions.',
   'UPDATE', 2310, 'integration.manage'),
  ('abdm.audit.read', 'INTEGRATION', 'abdm_activity', 'read', 'ABDM', 'ABDM / ABHA',
   'View ABDM activity', 'See the hospital''s ABDM activity log (verifications, shares, links, consents, connection checks).',
   'VIEW', 2311, 'integration.read');

INSERT INTO auth_permissions (id, code, module_code, resource_code, action_code, description, status,
                              created_at, updated_at, version)
SELECT gen_random_uuid(), c.code, c.module_code, c.resource_code, c.action_code, c.description, 'ACTIVE', NOW(), NOW(), 0
FROM tmp_v39 c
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
FROM tmp_v39 c
WHERE p.code = c.code;

-- Platform-default grants: holders of the manage code.
INSERT INTO auth_role_permissions (id, role_id, permission_id, effect, status, created_at, updated_at, version)
SELECT gen_random_uuid(), rp.role_id, np.id, 'ALLOW', 'ACTIVE', NOW(), NOW(), 0
FROM tmp_v39 c
JOIN auth_permissions sp ON sp.code = c.source_code
JOIN auth_role_permissions rp ON rp.permission_id = sp.id AND rp.status = 'ACTIVE' AND rp.effect = 'ALLOW'
JOIN auth_permissions np ON np.code = c.code
WHERE NOT EXISTS (SELECT 1 FROM auth_role_permissions x WHERE x.role_id = rp.role_id AND x.permission_id = np.id);

-- Organisation / hospital restrictions of the manage code also restrict the new code.
INSERT INTO auth_role_permission_overrides (id, tenant_id, hospital_id, role_id, permission_id, decision, reason,
                                            created_at, updated_at)
SELECT gen_random_uuid(), o.tenant_id, o.hospital_id, o.role_id, np.id, 'DENY',
       'Copied from the restriction of ' || c.source_code || ' (V39)', NOW(), NOW()
FROM tmp_v39 c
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
FROM tmp_v39 c
JOIN auth_permissions p ON p.code = c.code
CROSS JOIN (VALUES ('TENANT'), ('HOSPITAL')) AS t(target)
WHERE NOT EXISTS (SELECT 1 FROM auth_permission_delegation_rules d
                  WHERE d.permission_id = p.id AND d.tenant_id IS NULL AND d.target_scope = t.target);
