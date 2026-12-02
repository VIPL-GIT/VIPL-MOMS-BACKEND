-- Phase 24: billing and revenue cycle permissions. Same source-code pattern as V39-V42: each new code is granted to
-- the roles that already hold its source code, and organisation / hospital restrictions of the source are copied.
--
--   billing.charge.manual       Add catalogue-priced nursing / consumable / procedure charges   <- billing.invoice.create
--   billing.charge.reverse      Reverse a wrong charge (supervisor)                             <- billing.refund.approve
--   billing.creditnote.issue    Issue credit notes against issued invoices (supervisor)         <- billing.refund.approve
--   billing.settlement.manage   Finalise room charges, settle and reopen visit accounts         <- billing.invoice.create
--   billing.payer.manage        Payer / insurance details of a visit, payer shortfall           <- billing.claim.manage
--   billing.payment.reconcile   Mark card / UPI / bank references reconciled or disputed        <- finance.read
--   billing.discount.apply      Apply discounts within the cashier limit (exists since V28)
--   billing.report.read         Financial reports (collections, revenue, receivables)          <- finance.read, and
--                               reports.dashboard.read holders that already hold billing.read
--   billing.policy.manage       Hospital billing policy and tax rules                          <- healthcare.service.manage
-- Doctors, nurses and clinical roles hold none of the source codes and get none of these.

CREATE TEMP TABLE tmp_v43(code varchar(160), module_code varchar(80), resource_code varchar(80), action_code varchar(80),
                          submodule_code varchar(80), submodule_name varchar(150), display_name varchar(200),
                          description varchar(1000), category varchar(20), display_order int, source_code varchar(160)) ON COMMIT DROP;
INSERT INTO tmp_v43 VALUES
  ('billing.charge.manual', 'BILLING', 'charge', 'manual', 'BILLING_CHARGES', 'Charges', 'Add billable services by hand',
   'Add catalogue-priced nursing services, consumables and procedures to a visit bill.', 'CREATE', 1710, 'billing.invoice.create'),
  ('billing.charge.reverse', 'BILLING', 'charge', 'reverse', 'BILLING_CHARGES', 'Charges', 'Reverse charges',
   'Void or reverse a wrong charge with a reason.', 'APPROVE', 1720, 'billing.refund.approve'),
  ('billing.creditnote.issue', 'BILLING', 'credit-note', 'issue', 'BILLING_CHARGES', 'Charges', 'Issue credit notes',
   'Credit returns and reversals against issued invoices.', 'APPROVE', 1730, 'billing.refund.approve'),
  ('billing.settlement.manage', 'BILLING', 'settlement', 'manage', 'BILLING_SETTLEMENT', 'Settlement', 'Settle visit accounts',
   'Finalise room charges, settle and reopen OPD / IPD accounts.', 'UPDATE', 1740, 'billing.invoice.create'),
  ('billing.payer.manage', 'BILLING', 'payer', 'manage', 'BILLING_SETTLEMENT', 'Settlement', 'Manage payer details',
   'Record insurer / TPA / corporate / scheme details of a visit and move payer shortfalls to the patient.', 'UPDATE', 1750, 'billing.claim.manage'),
  ('billing.payment.reconcile', 'BILLING', 'payment', 'reconcile', 'BILLING_PAYMENTS', 'Payments', 'Reconcile payments',
   'Mark card, UPI, bank and cheque references as reconciled or disputed.', 'APPROVE', 1760, 'finance.read'),
  ('billing.report.read', 'BILLING', 'report', 'read', 'BILLING_REPORTS', 'Reports', 'View financial reports',
   'Collections, billed revenue, receivables, deposits held, refunds and discounts.', 'VIEW', 1770, 'finance.read'),
  ('billing.report.read', 'BILLING', 'report', 'read', 'BILLING_REPORTS', 'Reports', 'View financial reports',
   'Collections, billed revenue, receivables, deposits held, refunds and discounts.', 'VIEW', 1770, 'reports.dashboard.read'),
  ('billing.policy.manage', 'BILLING', 'policy', 'manage', 'BILLING_SETTINGS', 'Billing settings', 'Manage billing policy',
   'Room-charge rules, diagnostic charge point, discount limits, GSTIN and tax rules of the hospital.', 'UPDATE', 1780, 'healthcare.service.manage');

INSERT INTO auth_permissions (id, code, module_code, resource_code, action_code, description, status,
                              created_at, updated_at, version)
SELECT gen_random_uuid(), c.code, c.module_code, c.resource_code, c.action_code, c.description, 'ACTIVE', NOW(), NOW(), 0
FROM (SELECT DISTINCT ON (code) * FROM tmp_v43 ORDER BY code, display_order) c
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
FROM (SELECT DISTINCT ON (code) * FROM tmp_v43 ORDER BY code, display_order) c
WHERE p.code = c.code;

-- Platform-default grants: holders of the manage code.
INSERT INTO auth_role_permissions (id, role_id, permission_id, effect, status, created_at, updated_at, version)
SELECT gen_random_uuid(), g.role_id, g.permission_id, 'ALLOW', 'ACTIVE', NOW(), NOW(), 0
FROM (SELECT DISTINCT rp.role_id, np.id AS permission_id
      FROM tmp_v43 c
      JOIN auth_permissions sp ON sp.code = c.source_code
      JOIN auth_role_permissions rp ON rp.permission_id = sp.id AND rp.status = 'ACTIVE' AND rp.effect = 'ALLOW'
      JOIN auth_permissions np ON np.code = c.code
      -- Dashboard viewers get financial reports only if they can already read billing (not HODs or department admins).
      WHERE c.source_code <> 'reports.dashboard.read'
         OR EXISTS (SELECT 1 FROM auth_role_permissions b JOIN auth_permissions bp ON bp.id = b.permission_id
                    WHERE b.role_id = rp.role_id AND bp.code = 'billing.read' AND b.status = 'ACTIVE' AND b.effect = 'ALLOW')) g
WHERE NOT EXISTS (SELECT 1 FROM auth_role_permissions x WHERE x.role_id = g.role_id AND x.permission_id = g.permission_id);

-- Organisation / hospital restrictions of the manage code also restrict the new code.
INSERT INTO auth_role_permission_overrides (id, tenant_id, hospital_id, role_id, permission_id, decision, reason,
                                            created_at, updated_at)
SELECT gen_random_uuid(), o.tenant_id, o.hospital_id, o.role_id, o.permission_id, 'DENY', o.reason, NOW(), NOW()
FROM (SELECT DISTINCT ON (o.tenant_id, o.hospital_id, o.role_id, np.id) o.tenant_id, o.hospital_id, o.role_id, np.id AS permission_id,
             'Copied from the restriction of ' || c.source_code || ' (V43)' AS reason
      FROM tmp_v43 c
      JOIN auth_permissions sp ON sp.code = c.source_code
      JOIN auth_role_permission_overrides o ON o.permission_id = sp.id AND o.decision = 'DENY'
      JOIN auth_permissions np ON np.code = c.code
      WHERE c.source_code <> 'reports.dashboard.read'
      ORDER BY o.tenant_id, o.hospital_id, o.role_id, np.id) o
WHERE NOT EXISTS (SELECT 1 FROM auth_role_permission_overrides x
                  WHERE x.permission_id = o.permission_id AND x.tenant_id = o.tenant_id
                    AND x.hospital_id IS NOT DISTINCT FROM o.hospital_id
                    AND x.role_id IS NOT DISTINCT FROM o.role_id);

-- Default delegation, same rule as V29: hospital-scope, non-protected -> grant and deny delegable.
INSERT INTO auth_permission_delegation_rules (id, permission_id, tenant_id, target_scope, allow_grant, allow_deny,
                                              active, created_at, updated_at, version)
SELECT gen_random_uuid(), p.id, NULL, t.target, TRUE, TRUE, TRUE, NOW(), NOW(), 0
FROM (SELECT DISTINCT code FROM tmp_v43) c
JOIN auth_permissions p ON p.code = c.code
CROSS JOIN (VALUES ('TENANT'), ('HOSPITAL')) AS t(target)
WHERE NOT EXISTS (SELECT 1 FROM auth_permission_delegation_rules d
                  WHERE d.permission_id = p.id AND d.tenant_id IS NULL AND d.target_scope = t.target);
