-- Patient lifecycle supervision.
-- 1. New permission for the supervised merge (healthcare-consumer-service POST /patients/{id}/merge).
-- 2. Until now no role held healthcare.consumer.status.update, so patient status could never be changed.
--    Hospital administrators and the medical superintendent supervise patient records: they get status
--    changes, merge and demographic correction. Front-desk roles keep registration (manage) only.
INSERT INTO auth_permissions(id, code, module_code, resource_code, action_code, description, status, created_at, updated_at, version)
VALUES ('10000000-0000-0000-0023-000000000001', 'healthcare.consumer.merge', 'HEALTHCARE', 'consumer.merge', 'merge',
        'Merge duplicate patient records (supervised)', 'ACTIVE', NOW(), NOW(), 0)
ON CONFLICT(code) DO NOTHING;

INSERT INTO auth_role_permissions(id, role_id, permission_id, effect, status, created_at, updated_at, version)
SELECT gen_random_uuid(), r.id, p.id, 'ALLOW', 'ACTIVE', NOW(), NOW(), 0
FROM auth_roles r CROSS JOIN auth_permissions p
WHERE r.code IN ('HOSPITAL_SUPER_ADMIN', 'HOSPITAL_ADMIN', 'MEDICAL_SUPERINTENDENT')
  AND p.code IN ('healthcare.consumer.read', 'healthcare.consumer.manage',
                 'healthcare.consumer.status.update', 'healthcare.consumer.merge')
ON CONFLICT(role_id, permission_id) DO NOTHING;
