-- Phase 6: MOMS Patient app (own records through verified patient links) and hospital reminder settings.
INSERT INTO auth_permissions (id, code, module_code, resource_code, action_code, description, status, created_at, updated_at, version) VALUES
('10000000-0000-0000-0006-000000000001','patient.self.read','PATIENT_SELF','own_records','read','Read the records of patients linked to my app account','ACTIVE',NOW(),NOW(),0),
('10000000-0000-0000-0006-000000000002','patient.self.book','PATIENT_SELF','own_appointments','book','Book and cancel appointments for patients linked to my app account','ACTIVE',NOW(),NOW(),0),
('10000000-0000-0000-0006-000000000003','patient.self.link','PATIENT_SELF','patient_link','manage','Link my app account to my hospital patient record (OTP to the registered mobile)','ACTIVE',NOW(),NOW(),0),
('10000000-0000-0000-0006-000000000004','notification.settings.manage','NOTIFICATION','settings','manage','Change the hospital''s reminder timings','ACTIVE',NOW(),NOW(),0)
ON CONFLICT (code) DO NOTHING;

INSERT INTO auth_role_permissions (id, role_id, permission_id, effect, status, created_at, updated_at, version)
SELECT gen_random_uuid(), r.id, p.id, 'ALLOW', 'ACTIVE', NOW(), NOW(), 0
FROM auth_roles r JOIN auth_permissions p ON p.code IN ('patient.self.read', 'patient.self.book', 'patient.self.link')
WHERE r.code = 'HEALTHCARE_USER_CONSUMER'
  AND NOT EXISTS (SELECT 1 FROM auth_role_permissions x WHERE x.role_id = r.id AND x.permission_id = p.id);

-- Whoever may manage notification templates for a hospital may also set its reminder timings.
INSERT INTO auth_role_permissions (id, role_id, permission_id, effect, status, created_at, updated_at, version)
SELECT gen_random_uuid(), rp.role_id, p.id, 'ALLOW', 'ACTIVE', NOW(), NOW(), 0
FROM auth_role_permissions rp
JOIN auth_permissions t ON t.id = rp.permission_id AND t.code = 'notification.template.manage'
JOIN auth_permissions p ON p.code = 'notification.settings.manage'
WHERE rp.status = 'ACTIVE'
  AND NOT EXISTS (SELECT 1 FROM auth_role_permissions x WHERE x.role_id = rp.role_id AND x.permission_id = p.id);
