-- Clinical and operational RBAC catalog for the Swasthya HMS business services.
-- Generated from tools/rbac/matrix.py (single source of truth; also rendered into docs/PERMISSION_MATRIX.md).
-- Idempotent: safe on databases that already contain some of these rows.

INSERT INTO auth_permissions (id, code, module_code, resource_code, action_code, description, status, created_at, updated_at, version) VALUES
(gen_random_uuid(), 'healthcare.consumer.read', 'HEALTHCARE', 'consumer', 'read', 'View patients registered at the hospital', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'healthcare.consumer.manage', 'HEALTHCARE', 'consumer', 'manage', 'Register and update patients, contacts and consents', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'healthcare.consumer.status.update', 'HEALTHCARE', 'consumer.status', 'update', 'Mark patients inactive or deceased', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'healthcare.service.read', 'HEALTHCARE', 'service', 'read', 'View the service catalog and prices', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'healthcare.service.manage', 'HEALTHCARE', 'service', 'manage', 'Manage services, tariffs and packages', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'appointment.read', 'APPOINTMENT', 'appointment', 'read', 'View schedules, availability and appointments', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'appointment.book', 'APPOINTMENT', 'appointment', 'book', 'Book and reschedule appointments', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'appointment.checkin', 'APPOINTMENT', 'appointment', 'checkin', 'Check in patients and mark no-shows', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'appointment.cancel', 'APPOINTMENT', 'appointment', 'cancel', 'Cancel appointments', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'appointment.consult', 'APPOINTMENT', 'appointment', 'consult', 'Start and complete consultations', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'appointment.manage', 'APPOINTMENT', 'appointment', 'manage', 'Act on appointments of other doctors', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'appointment.schedule.manage', 'APPOINTMENT', 'schedule', 'manage', 'Manage doctor schedules and unavailability', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'treatment.read', 'TREATMENT', 'treatment', 'read', 'View encounters, orders and prescriptions', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'treatment.encounter.manage', 'TREATMENT', 'encounter', 'manage', 'Open and document encounters', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'treatment.encounter.override', 'TREATMENT', 'encounter', 'override', 'Document encounters of other clinicians', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'treatment.vitals.record', 'TREATMENT', 'vitals', 'record', 'Record vital signs', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'treatment.order.create', 'TREATMENT', 'order', 'create', 'Place and cancel clinical orders', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'treatment.prescribe', 'TREATMENT', 'treatment', 'prescribe', 'Issue and cancel prescriptions', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'treatment.surgery.manage', 'TREATMENT', 'surgery', 'manage', 'Schedule and run operation theatre workflow', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'medicine.read', 'MEDICINE', 'medicine', 'read', 'View the formulary', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'medicine.manage', 'MEDICINE', 'medicine', 'manage', 'Manage the formulary', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'pharmacy.read', 'PHARMACY', 'pharmacy', 'read', 'View pharmacy stock and prescription queue', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'pharmacy.store.manage', 'PHARMACY', 'store', 'manage', 'Manage pharmacy stores and reorder policies', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'pharmacy.stock.manage', 'PHARMACY', 'stock', 'manage', 'Receive medicine stock', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'pharmacy.stock.adjust', 'PHARMACY', 'stock', 'adjust', 'Adjust and quarantine medicine stock', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'pharmacy.dispense', 'PHARMACY', 'pharmacy', 'dispense', 'Dispense, return, and give pharmacy discharge clearance', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'laboratory.read', 'LABORATORY', 'laboratory', 'read', 'View laboratory worklist and reports', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'laboratory.master.manage', 'LABORATORY', 'master', 'manage', 'Manage laboratory tests and parameters', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'laboratory.sample.collect', 'LABORATORY', 'sample', 'collect', 'Collect specimens', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'laboratory.result.enter', 'LABORATORY', 'result', 'enter', 'Receive specimens and enter results', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'laboratory.result.verify', 'LABORATORY', 'result', 'verify', 'Verify and release laboratory results', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'laboratory.result.self-verify', 'LABORATORY', 'result', 'self-verify', 'Verify results one personally entered (single-person labs only)', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'radiology.read', 'RADIOLOGY', 'radiology', 'read', 'View imaging worklist', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'radiology.master.manage', 'RADIOLOGY', 'master', 'manage', 'Manage imaging examinations', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'radiology.study.perform', 'RADIOLOGY', 'study', 'perform', 'Schedule and perform imaging studies', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'radiology.report.write', 'RADIOLOGY', 'report', 'write', 'Write imaging reports', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'radiology.report.verify', 'RADIOLOGY', 'report', 'verify', 'Verify imaging reports', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'radiology.report.self-verify', 'RADIOLOGY', 'report', 'self-verify', 'Verify one''s own imaging reports', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'admission.read', 'ADMISSION', 'admission', 'read', 'View admissions, beds and ER board', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'admission.ward.manage', 'ADMISSION', 'ward', 'manage', 'Manage wards and ward beds', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'admission.admit', 'ADMISSION', 'admission', 'admit', 'Admit and cancel admissions', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'admission.transfer', 'ADMISSION', 'admission', 'transfer', 'Transfer patients between beds', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'admission.nursing.manage', 'ADMISSION', 'nursing', 'manage', 'Record nursing observations and nursing clearance', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'admission.discharge', 'ADMISSION', 'admission', 'discharge', 'Initiate and complete discharges', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'admission.discharge.override-billing', 'ADMISSION', 'discharge', 'override-billing', 'Discharge with outstanding dues (approved credit)', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'admission.housekeeping.update', 'ADMISSION', 'housekeeping', 'update', 'Update bed housekeeping status', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'emergency.manage', 'EMERGENCY', 'emergency', 'manage', 'Register, triage and disposition emergency patients', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'billing.read', 'BILLING', 'billing', 'read', 'View charges, invoices and payments', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'billing.invoice.create', 'BILLING', 'invoice', 'create', 'Create, discount and issue invoices', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'billing.invoice.cancel', 'BILLING', 'invoice', 'cancel', 'Cancel invoices', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'billing.payment.collect', 'BILLING', 'payment', 'collect', 'Collect payments, deposits and request refunds', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'billing.payment.reverse', 'BILLING', 'payment', 'reverse', 'Reverse payments', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'billing.refund.approve', 'BILLING', 'refund', 'approve', 'Approve, reject and pay out refunds', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'billing.discount.approve', 'BILLING', 'discount', 'approve', 'Approve discounts above the threshold', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'billing.claim.manage', 'BILLING', 'claim', 'manage', 'Manage insurance / TPA claims', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'finance.read', 'FINANCE', 'finance', 'read', 'View financial ledgers', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'records.read', 'RECORDS', 'records', 'read', 'View allergies, problems, alerts and documents', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'records.manage', 'RECORDS', 'records', 'manage', 'Maintain allergies, problems, alerts and documents', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'inventory.read', 'INVENTORY', 'inventory', 'read', 'View stores, items, stock and purchase orders', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'inventory.master.manage', 'INVENTORY', 'master', 'manage', 'Manage suppliers, stores, items and assets', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'inventory.requisition.create', 'INVENTORY', 'requisition', 'create', 'Raise purchase requisitions', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'inventory.procurement.manage', 'INVENTORY', 'procurement', 'manage', 'Create, send and cancel purchase orders', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'inventory.procurement.approve', 'INVENTORY', 'procurement', 'approve', 'Approve requisitions and purchase orders', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'inventory.stock.receive', 'INVENTORY', 'stock', 'receive', 'Receive goods against purchase orders', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'inventory.stock.issue', 'INVENTORY', 'stock', 'issue', 'Issue stock to departments', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'inventory.stock.adjust', 'INVENTORY', 'stock', 'adjust', 'Adjust inventory stock', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'reports.dashboard.read', 'REPORTS', 'dashboard', 'read', 'View operational dashboards', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'audit.read', 'AUDIT', 'audit', 'read', 'Search the audit trail', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'audit.patient-access.read', 'AUDIT', 'patient-access', 'read', 'View patient access logs', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'integration.read', 'INTEGRATION', 'integration', 'read', 'View integrations and webhook deliveries', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'integration.manage', 'INTEGRATION', 'integration', 'manage', 'Manage external systems and webhooks', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'integration.fhir.read', 'INTEGRATION', 'fhir', 'read', 'Export FHIR resources', 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'department.read', 'DEPARTMENT', 'department', 'read', 'View departments (pre-existing permission; granted to clinical and front-office roles for pickers)', 'ACTIVE', NOW(), NOW(), 0)
ON CONFLICT (code) DO NOTHING;

INSERT INTO auth_roles (id, code, name, description, system_defined, status, created_at, updated_at, version) VALUES
(gen_random_uuid(), 'DOCTOR', 'Doctor', 'Swasthya HMS clinical/operational role', TRUE, 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'SURGEON', 'Surgeon', 'Swasthya HMS clinical/operational role', TRUE, 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'NURSE', 'Nurse', 'Swasthya HMS clinical/operational role', TRUE, 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'EMERGENCY_STAFF', 'Emergency staff', 'Swasthya HMS clinical/operational role', TRUE, 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'RECEPTIONIST', 'Receptionist / front office', 'Swasthya HMS clinical/operational role', TRUE, 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'LAB_TECHNICIAN', 'Laboratory technician', 'Swasthya HMS clinical/operational role', TRUE, 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'PATHOLOGIST', 'Pathologist', 'Swasthya HMS clinical/operational role', TRUE, 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'RADIOLOGY_TECHNICIAN', 'Radiology technician', 'Swasthya HMS clinical/operational role', TRUE, 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'RADIOLOGIST', 'Radiologist', 'Swasthya HMS clinical/operational role', TRUE, 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'PHARMACIST', 'Pharmacist', 'Swasthya HMS clinical/operational role', TRUE, 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'BILLING_STAFF', 'Billing staff', 'Swasthya HMS clinical/operational role', TRUE, 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'BILLING_SUPERVISOR', 'Billing supervisor', 'Swasthya HMS clinical/operational role', TRUE, 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'FINANCE_STAFF', 'Finance staff', 'Swasthya HMS clinical/operational role', TRUE, 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'INVENTORY_MANAGER', 'Inventory manager', 'Swasthya HMS clinical/operational role', TRUE, 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'PROCUREMENT_APPROVER', 'Procurement approver', 'Swasthya HMS clinical/operational role', TRUE, 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'HOUSEKEEPING', 'Housekeeping', 'Swasthya HMS clinical/operational role', TRUE, 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'MEDICAL_SUPERINTENDENT', 'Medical superintendent', 'Swasthya HMS clinical/operational role', TRUE, 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'AUDITOR', 'Compliance auditor', 'Swasthya HMS clinical/operational role', TRUE, 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'INTEGRATION_ADMIN', 'Integration administrator', 'Swasthya HMS clinical/operational role', TRUE, 'ACTIVE', NOW(), NOW(), 0)
ON CONFLICT (code) DO NOTHING;

INSERT INTO auth_role_permissions (id, role_id, permission_id, effect, status, created_at, updated_at, version)
SELECT gen_random_uuid(), r.id, p.id, 'ALLOW', 'ACTIVE', NOW(), NOW(), 0
FROM auth_roles r CROSS JOIN auth_permissions p
WHERE r.code = 'DOCTOR' AND p.code IN ('admission.admit', 'admission.discharge', 'admission.read', 'appointment.consult', 'appointment.read', 'department.read', 'emergency.manage', 'healthcare.consumer.read', 'healthcare.service.read', 'laboratory.read', 'medicine.read', 'radiology.read', 'records.manage', 'records.read', 'treatment.encounter.manage', 'treatment.order.create', 'treatment.prescribe', 'treatment.read', 'treatment.vitals.record')
ON CONFLICT (role_id, permission_id) DO NOTHING;

INSERT INTO auth_role_permissions (id, role_id, permission_id, effect, status, created_at, updated_at, version)
SELECT gen_random_uuid(), r.id, p.id, 'ALLOW', 'ACTIVE', NOW(), NOW(), 0
FROM auth_roles r CROSS JOIN auth_permissions p
WHERE r.code = 'SURGEON' AND p.code IN ('admission.admit', 'admission.discharge', 'admission.read', 'appointment.consult', 'appointment.read', 'department.read', 'healthcare.consumer.read', 'healthcare.service.read', 'laboratory.read', 'medicine.read', 'radiology.read', 'records.manage', 'records.read', 'treatment.encounter.manage', 'treatment.order.create', 'treatment.prescribe', 'treatment.read', 'treatment.surgery.manage')
ON CONFLICT (role_id, permission_id) DO NOTHING;

INSERT INTO auth_role_permissions (id, role_id, permission_id, effect, status, created_at, updated_at, version)
SELECT gen_random_uuid(), r.id, p.id, 'ALLOW', 'ACTIVE', NOW(), NOW(), 0
FROM auth_roles r CROSS JOIN auth_permissions p
WHERE r.code = 'NURSE' AND p.code IN ('admission.housekeeping.update', 'admission.nursing.manage', 'admission.read', 'admission.transfer', 'appointment.read', 'department.read', 'emergency.manage', 'healthcare.consumer.read', 'healthcare.service.read', 'laboratory.read', 'laboratory.sample.collect', 'medicine.read', 'records.read', 'treatment.read', 'treatment.vitals.record')
ON CONFLICT (role_id, permission_id) DO NOTHING;

INSERT INTO auth_role_permissions (id, role_id, permission_id, effect, status, created_at, updated_at, version)
SELECT gen_random_uuid(), r.id, p.id, 'ALLOW', 'ACTIVE', NOW(), NOW(), 0
FROM auth_roles r CROSS JOIN auth_permissions p
WHERE r.code = 'EMERGENCY_STAFF' AND p.code IN ('admission.admit', 'admission.read', 'appointment.read', 'department.read', 'emergency.manage', 'healthcare.consumer.manage', 'healthcare.consumer.read', 'healthcare.service.read', 'medicine.read', 'records.read', 'treatment.read', 'treatment.vitals.record')
ON CONFLICT (role_id, permission_id) DO NOTHING;

INSERT INTO auth_role_permissions (id, role_id, permission_id, effect, status, created_at, updated_at, version)
SELECT gen_random_uuid(), r.id, p.id, 'ALLOW', 'ACTIVE', NOW(), NOW(), 0
FROM auth_roles r CROSS JOIN auth_permissions p
WHERE r.code = 'RECEPTIONIST' AND p.code IN ('admission.read', 'appointment.book', 'appointment.cancel', 'appointment.checkin', 'appointment.read', 'department.read', 'healthcare.consumer.manage', 'healthcare.consumer.read', 'healthcare.service.read')
ON CONFLICT (role_id, permission_id) DO NOTHING;

INSERT INTO auth_role_permissions (id, role_id, permission_id, effect, status, created_at, updated_at, version)
SELECT gen_random_uuid(), r.id, p.id, 'ALLOW', 'ACTIVE', NOW(), NOW(), 0
FROM auth_roles r CROSS JOIN auth_permissions p
WHERE r.code = 'LAB_TECHNICIAN' AND p.code IN ('healthcare.consumer.read', 'laboratory.read', 'laboratory.result.enter', 'laboratory.sample.collect')
ON CONFLICT (role_id, permission_id) DO NOTHING;

INSERT INTO auth_role_permissions (id, role_id, permission_id, effect, status, created_at, updated_at, version)
SELECT gen_random_uuid(), r.id, p.id, 'ALLOW', 'ACTIVE', NOW(), NOW(), 0
FROM auth_roles r CROSS JOIN auth_permissions p
WHERE r.code = 'PATHOLOGIST' AND p.code IN ('healthcare.consumer.read', 'laboratory.master.manage', 'laboratory.read', 'laboratory.result.enter', 'laboratory.result.verify', 'treatment.read')
ON CONFLICT (role_id, permission_id) DO NOTHING;

INSERT INTO auth_role_permissions (id, role_id, permission_id, effect, status, created_at, updated_at, version)
SELECT gen_random_uuid(), r.id, p.id, 'ALLOW', 'ACTIVE', NOW(), NOW(), 0
FROM auth_roles r CROSS JOIN auth_permissions p
WHERE r.code = 'RADIOLOGY_TECHNICIAN' AND p.code IN ('healthcare.consumer.read', 'radiology.read', 'radiology.study.perform')
ON CONFLICT (role_id, permission_id) DO NOTHING;

INSERT INTO auth_role_permissions (id, role_id, permission_id, effect, status, created_at, updated_at, version)
SELECT gen_random_uuid(), r.id, p.id, 'ALLOW', 'ACTIVE', NOW(), NOW(), 0
FROM auth_roles r CROSS JOIN auth_permissions p
WHERE r.code = 'RADIOLOGIST' AND p.code IN ('healthcare.consumer.read', 'radiology.master.manage', 'radiology.read', 'radiology.report.verify', 'radiology.report.write', 'radiology.study.perform', 'treatment.read')
ON CONFLICT (role_id, permission_id) DO NOTHING;

INSERT INTO auth_role_permissions (id, role_id, permission_id, effect, status, created_at, updated_at, version)
SELECT gen_random_uuid(), r.id, p.id, 'ALLOW', 'ACTIVE', NOW(), NOW(), 0
FROM auth_roles r CROSS JOIN auth_permissions p
WHERE r.code = 'PHARMACIST' AND p.code IN ('healthcare.consumer.read', 'medicine.manage', 'medicine.read', 'pharmacy.dispense', 'pharmacy.read', 'pharmacy.stock.adjust', 'pharmacy.stock.manage', 'pharmacy.store.manage', 'records.read', 'treatment.read')
ON CONFLICT (role_id, permission_id) DO NOTHING;

INSERT INTO auth_role_permissions (id, role_id, permission_id, effect, status, created_at, updated_at, version)
SELECT gen_random_uuid(), r.id, p.id, 'ALLOW', 'ACTIVE', NOW(), NOW(), 0
FROM auth_roles r CROSS JOIN auth_permissions p
WHERE r.code = 'BILLING_STAFF' AND p.code IN ('billing.claim.manage', 'billing.invoice.create', 'billing.payment.collect', 'billing.read', 'department.read', 'healthcare.consumer.read', 'healthcare.service.read')
ON CONFLICT (role_id, permission_id) DO NOTHING;

INSERT INTO auth_role_permissions (id, role_id, permission_id, effect, status, created_at, updated_at, version)
SELECT gen_random_uuid(), r.id, p.id, 'ALLOW', 'ACTIVE', NOW(), NOW(), 0
FROM auth_roles r CROSS JOIN auth_permissions p
WHERE r.code = 'BILLING_SUPERVISOR' AND p.code IN ('admission.discharge.override-billing', 'admission.read', 'billing.claim.manage', 'billing.discount.approve', 'billing.invoice.cancel', 'billing.invoice.create', 'billing.payment.collect', 'billing.payment.reverse', 'billing.read', 'billing.refund.approve', 'finance.read', 'healthcare.consumer.read')
ON CONFLICT (role_id, permission_id) DO NOTHING;

INSERT INTO auth_role_permissions (id, role_id, permission_id, effect, status, created_at, updated_at, version)
SELECT gen_random_uuid(), r.id, p.id, 'ALLOW', 'ACTIVE', NOW(), NOW(), 0
FROM auth_roles r CROSS JOIN auth_permissions p
WHERE r.code = 'FINANCE_STAFF' AND p.code IN ('billing.read', 'finance.read', 'inventory.read', 'reports.dashboard.read')
ON CONFLICT (role_id, permission_id) DO NOTHING;

INSERT INTO auth_role_permissions (id, role_id, permission_id, effect, status, created_at, updated_at, version)
SELECT gen_random_uuid(), r.id, p.id, 'ALLOW', 'ACTIVE', NOW(), NOW(), 0
FROM auth_roles r CROSS JOIN auth_permissions p
WHERE r.code = 'INVENTORY_MANAGER' AND p.code IN ('inventory.master.manage', 'inventory.procurement.manage', 'inventory.read', 'inventory.requisition.create', 'inventory.stock.adjust', 'inventory.stock.issue', 'inventory.stock.receive')
ON CONFLICT (role_id, permission_id) DO NOTHING;

INSERT INTO auth_role_permissions (id, role_id, permission_id, effect, status, created_at, updated_at, version)
SELECT gen_random_uuid(), r.id, p.id, 'ALLOW', 'ACTIVE', NOW(), NOW(), 0
FROM auth_roles r CROSS JOIN auth_permissions p
WHERE r.code = 'PROCUREMENT_APPROVER' AND p.code IN ('inventory.procurement.approve', 'inventory.read')
ON CONFLICT (role_id, permission_id) DO NOTHING;

INSERT INTO auth_role_permissions (id, role_id, permission_id, effect, status, created_at, updated_at, version)
SELECT gen_random_uuid(), r.id, p.id, 'ALLOW', 'ACTIVE', NOW(), NOW(), 0
FROM auth_roles r CROSS JOIN auth_permissions p
WHERE r.code = 'HOUSEKEEPING' AND p.code IN ('admission.housekeeping.update', 'admission.read')
ON CONFLICT (role_id, permission_id) DO NOTHING;

INSERT INTO auth_role_permissions (id, role_id, permission_id, effect, status, created_at, updated_at, version)
SELECT gen_random_uuid(), r.id, p.id, 'ALLOW', 'ACTIVE', NOW(), NOW(), 0
FROM auth_roles r CROSS JOIN auth_permissions p
WHERE r.code = 'MEDICAL_SUPERINTENDENT' AND p.code IN ('admission.discharge.override-billing', 'admission.read', 'appointment.manage', 'appointment.read', 'audit.patient-access.read', 'audit.read', 'billing.read', 'department.read', 'healthcare.consumer.read', 'healthcare.service.read', 'laboratory.read', 'medicine.read', 'pharmacy.read', 'radiology.read', 'records.read', 'reports.dashboard.read', 'treatment.encounter.override', 'treatment.read')
ON CONFLICT (role_id, permission_id) DO NOTHING;

INSERT INTO auth_role_permissions (id, role_id, permission_id, effect, status, created_at, updated_at, version)
SELECT gen_random_uuid(), r.id, p.id, 'ALLOW', 'ACTIVE', NOW(), NOW(), 0
FROM auth_roles r CROSS JOIN auth_permissions p
WHERE r.code = 'AUDITOR' AND p.code IN ('audit.patient-access.read', 'audit.read', 'reports.dashboard.read')
ON CONFLICT (role_id, permission_id) DO NOTHING;

INSERT INTO auth_role_permissions (id, role_id, permission_id, effect, status, created_at, updated_at, version)
SELECT gen_random_uuid(), r.id, p.id, 'ALLOW', 'ACTIVE', NOW(), NOW(), 0
FROM auth_roles r CROSS JOIN auth_permissions p
WHERE r.code = 'INTEGRATION_ADMIN' AND p.code IN ('integration.fhir.read', 'integration.manage', 'integration.read')
ON CONFLICT (role_id, permission_id) DO NOTHING;

INSERT INTO auth_role_permissions (id, role_id, permission_id, effect, status, created_at, updated_at, version)
SELECT gen_random_uuid(), r.id, p.id, 'ALLOW', 'ACTIVE', NOW(), NOW(), 0
FROM auth_roles r CROSS JOIN auth_permissions p
WHERE r.code = 'HOSPITAL_ADMIN' AND p.code IN ('admission.read', 'admission.ward.manage', 'appointment.read', 'appointment.schedule.manage', 'audit.read', 'billing.read', 'healthcare.consumer.read', 'healthcare.service.manage', 'healthcare.service.read', 'integration.manage', 'integration.read', 'inventory.master.manage', 'inventory.read', 'laboratory.master.manage', 'laboratory.read', 'medicine.manage', 'medicine.read', 'pharmacy.read', 'pharmacy.store.manage', 'radiology.master.manage', 'radiology.read', 'reports.dashboard.read')
ON CONFLICT (role_id, permission_id) DO NOTHING;

INSERT INTO auth_role_permissions (id, role_id, permission_id, effect, status, created_at, updated_at, version)
SELECT gen_random_uuid(), r.id, p.id, 'ALLOW', 'ACTIVE', NOW(), NOW(), 0
FROM auth_roles r CROSS JOIN auth_permissions p
WHERE r.code = 'HOSPITAL_SUPER_ADMIN' AND p.code IN ('admission.read', 'admission.ward.manage', 'appointment.read', 'appointment.schedule.manage', 'audit.read', 'billing.read', 'healthcare.consumer.read', 'healthcare.service.manage', 'healthcare.service.read', 'integration.manage', 'integration.read', 'inventory.master.manage', 'inventory.read', 'laboratory.master.manage', 'laboratory.read', 'medicine.manage', 'medicine.read', 'pharmacy.read', 'pharmacy.store.manage', 'radiology.master.manage', 'radiology.read', 'reports.dashboard.read')
ON CONFLICT (role_id, permission_id) DO NOTHING;

INSERT INTO auth_role_permissions (id, role_id, permission_id, effect, status, created_at, updated_at, version)
SELECT gen_random_uuid(), r.id, p.id, 'ALLOW', 'ACTIVE', NOW(), NOW(), 0
FROM auth_roles r CROSS JOIN auth_permissions p
WHERE r.code = 'TENANT_SUPER_ADMIN' AND p.code IN ('admission.read', 'admission.ward.manage', 'appointment.read', 'appointment.schedule.manage', 'audit.read', 'billing.read', 'healthcare.consumer.read', 'healthcare.service.manage', 'healthcare.service.read', 'integration.manage', 'integration.read', 'inventory.master.manage', 'inventory.read', 'laboratory.master.manage', 'laboratory.read', 'medicine.manage', 'medicine.read', 'pharmacy.read', 'pharmacy.store.manage', 'radiology.master.manage', 'radiology.read', 'reports.dashboard.read')
ON CONFLICT (role_id, permission_id) DO NOTHING;

INSERT INTO auth_role_permissions (id, role_id, permission_id, effect, status, created_at, updated_at, version)
SELECT gen_random_uuid(), r.id, p.id, 'ALLOW', 'ACTIVE', NOW(), NOW(), 0
FROM auth_roles r CROSS JOIN auth_permissions p
WHERE r.code = 'HOD' AND p.code IN ('admission.read', 'appointment.read', 'appointment.schedule.manage', 'department.read', 'healthcare.consumer.read', 'healthcare.service.read', 'laboratory.read', 'medicine.read', 'radiology.read', 'records.read', 'reports.dashboard.read', 'treatment.read')
ON CONFLICT (role_id, permission_id) DO NOTHING;

INSERT INTO auth_role_permissions (id, role_id, permission_id, effect, status, created_at, updated_at, version)
SELECT gen_random_uuid(), r.id, p.id, 'ALLOW', 'ACTIVE', NOW(), NOW(), 0
FROM auth_roles r CROSS JOIN auth_permissions p
WHERE r.code = 'DEPARTMENT_ADMIN' AND p.code IN ('appointment.read', 'appointment.schedule.manage', 'healthcare.service.read', 'reports.dashboard.read')
ON CONFLICT (role_id, permission_id) DO NOTHING;

INSERT INTO auth_role_permissions (id, role_id, permission_id, effect, status, created_at, updated_at, version)
SELECT gen_random_uuid(), r.id, p.id, 'ALLOW', 'ACTIVE', NOW(), NOW(), 0
FROM auth_roles r CROSS JOIN auth_permissions p
WHERE r.code = 'BILLING' AND p.code IN ('billing.claim.manage', 'billing.invoice.create', 'billing.payment.collect', 'billing.read', 'department.read', 'healthcare.consumer.read', 'healthcare.service.read')
ON CONFLICT (role_id, permission_id) DO NOTHING;

INSERT INTO auth_role_permissions (id, role_id, permission_id, effect, status, created_at, updated_at, version)
SELECT gen_random_uuid(), r.id, p.id, 'ALLOW', 'ACTIVE', NOW(), NOW(), 0
FROM auth_roles r CROSS JOIN auth_permissions p
WHERE r.code = 'FINANCE' AND p.code IN ('billing.read', 'finance.read', 'inventory.read', 'reports.dashboard.read')
ON CONFLICT (role_id, permission_id) DO NOTHING;

INSERT INTO auth_role_permissions (id, role_id, permission_id, effect, status, created_at, updated_at, version)
SELECT gen_random_uuid(), r.id, p.id, 'ALLOW', 'ACTIVE', NOW(), NOW(), 0
FROM auth_roles r CROSS JOIN auth_permissions p
WHERE r.code = 'PARAMEDIC' AND p.code IN ('admission.admit', 'admission.read', 'appointment.read', 'department.read', 'emergency.manage', 'healthcare.consumer.manage', 'healthcare.consumer.read', 'healthcare.service.read', 'medicine.read', 'records.read', 'treatment.read', 'treatment.vitals.record')
ON CONFLICT (role_id, permission_id) DO NOTHING;

INSERT INTO auth_role_permissions (id, role_id, permission_id, effect, status, created_at, updated_at, version)
SELECT gen_random_uuid(), r.id, p.id, 'ALLOW', 'ACTIVE', NOW(), NOW(), 0
FROM auth_roles r CROSS JOIN auth_permissions p
WHERE r.code = 'THERAPIST' AND p.code IN ('appointment.consult', 'appointment.read', 'department.read', 'healthcare.consumer.read', 'healthcare.service.read', 'medicine.read', 'records.read', 'treatment.encounter.manage', 'treatment.read', 'treatment.vitals.record')
ON CONFLICT (role_id, permission_id) DO NOTHING;

INSERT INTO auth_role_permissions (id, role_id, permission_id, effect, status, created_at, updated_at, version)
SELECT gen_random_uuid(), r.id, p.id, 'ALLOW', 'ACTIVE', NOW(), NOW(), 0
FROM auth_roles r CROSS JOIN auth_permissions p
WHERE r.code = 'PHYSIOTHERAPIST' AND p.code IN ('appointment.consult', 'appointment.read', 'department.read', 'healthcare.consumer.read', 'healthcare.service.read', 'medicine.read', 'records.read', 'treatment.encounter.manage', 'treatment.read', 'treatment.vitals.record')
ON CONFLICT (role_id, permission_id) DO NOTHING;

INSERT INTO auth_role_permissions (id, role_id, permission_id, effect, status, created_at, updated_at, version)
SELECT gen_random_uuid(), r.id, p.id, 'ALLOW', 'ACTIVE', NOW(), NOW(), 0
FROM auth_roles r CROSS JOIN auth_permissions p
WHERE r.code = 'DIETITIAN' AND p.code IN ('appointment.consult', 'appointment.read', 'department.read', 'healthcare.consumer.read', 'healthcare.service.read', 'medicine.read', 'records.read', 'treatment.encounter.manage', 'treatment.read')
ON CONFLICT (role_id, permission_id) DO NOTHING;

INSERT INTO auth_role_permissions (id, role_id, permission_id, effect, status, created_at, updated_at, version)
SELECT gen_random_uuid(), r.id, p.id, 'ALLOW', 'ACTIVE', NOW(), NOW(), 0
FROM auth_roles r CROSS JOIN auth_permissions p
WHERE r.code = 'COUNSELLOR' AND p.code IN ('appointment.consult', 'appointment.read', 'healthcare.consumer.read', 'treatment.encounter.manage', 'treatment.read')
ON CONFLICT (role_id, permission_id) DO NOTHING;
