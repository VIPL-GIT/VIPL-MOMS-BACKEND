-- Server-side paging of the administrator user list filters by scope and account status.
CREATE INDEX IF NOT EXISTS idx_user_hospital_status ON auth_user_accounts (primary_hospital_id, account_status);
CREATE INDEX IF NOT EXISTS idx_user_org_status ON auth_user_accounts (organization_id, account_status);
