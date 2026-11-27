-- Complete the set of roles that Administration Service can grant to staff.
-- Provisioning V11 validates the role catalog before creating/updating an Auth user,
-- so every grantable role must already exist and be active.

INSERT INTO auth_roles
(id, code, name, description, system_defined, status, created_at, updated_at, version)
VALUES
(gen_random_uuid(), 'HOD', 'Head of Department',
 'Administration-managed Head of Department role', TRUE, 'ACTIVE', NOW(), NOW(), 0),
(gen_random_uuid(), 'DEPARTMENT_ADMIN', 'Department Administrator',
 'Administration-managed department operations administrator role', TRUE, 'ACTIVE', NOW(), NOW(), 0)
ON CONFLICT (code) DO NOTHING;
