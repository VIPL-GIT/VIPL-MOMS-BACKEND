-- department-service asks auth-service whether a department is still referenced before a permanent delete.
-- These partial indexes keep that check an index lookup on large hospitals.
CREATE INDEX IF NOT EXISTS idx_user_role_department
    ON auth_user_role_assignments(department_id) WHERE department_id IS NOT NULL;
CREATE INDEX IF NOT EXISTS idx_user_primary_department
    ON auth_user_accounts(primary_department_id) WHERE primary_department_id IS NOT NULL;
