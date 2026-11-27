-- Phase 6 performance: PostgreSQL does not index foreign-key columns automatically. Without these, joins and
-- every delete or key update on the parent table scan the child table (found with pg_constraint / pg_index).
CREATE INDEX IF NOT EXISTS idx_auth_role_permissions_permission_id ON auth_role_permissions (permission_id);
CREATE INDEX IF NOT EXISTS idx_auth_user_role_assignments_role_id ON auth_user_role_assignments (role_id);
CREATE INDEX IF NOT EXISTS idx_auth_refresh_tokens_session_id ON auth_refresh_tokens (session_id);
CREATE INDEX IF NOT EXISTS idx_auth_refresh_tokens_user_account_id ON auth_refresh_tokens (user_account_id);
CREATE INDEX IF NOT EXISTS idx_auth_login_attempts_user_account_id ON auth_login_attempts (user_account_id);
CREATE INDEX IF NOT EXISTS idx_auth_consumer_registrations_resulting_user ON auth_consumer_registrations (resulting_user_account_id) WHERE resulting_user_account_id IS NOT NULL;
