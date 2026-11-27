-- Phase 8 (dynamic RBAC), part 2: PLATFORM DEFAULTS -> TENANT OVERRIDES -> HOSPITAL OVERRIDES.
--
-- * Platform defaults are the existing auth_role_permissions rows (ALLOW / DENY).
-- * auth_role_permission_overrides holds explicit ALLOW / DENY decisions of an organisation (hospital_id NULL)
--   or of one hospital. INHERIT is the absence of a row. role_id NULL means "every role" and may only DENY.
-- * auth_permission_delegation_rules says which decisions organisation and hospital administrators may make.
-- * auth_authz_revisions is bumped by triggers on every table that affects access, so cached permission sets
--   are invalidated whatever code path made the change.

-- ------------------------------------------------------------------ roles: owner and assignable scope
ALTER TABLE auth_roles
    ADD COLUMN IF NOT EXISTS owner_tenant_id   UUID,
    ADD COLUMN IF NOT EXISTS owner_hospital_id UUID,
    ADD COLUMN IF NOT EXISTS assignable_scope  VARCHAR(20) NOT NULL DEFAULT 'HOSPITAL',
    ADD COLUMN IF NOT EXISTS policy_locked     BOOLEAN     NOT NULL DEFAULT FALSE;

ALTER TABLE auth_roles DROP CONSTRAINT IF EXISTS ck_auth_roles_assignable_scope;
ALTER TABLE auth_roles ADD CONSTRAINT ck_auth_roles_assignable_scope
    CHECK (assignable_scope IN ('PLATFORM', 'TENANT', 'HOSPITAL', 'SELF'));
ALTER TABLE auth_roles DROP CONSTRAINT IF EXISTS ck_auth_roles_owner;
ALTER TABLE auth_roles ADD CONSTRAINT ck_auth_roles_owner
    CHECK (owner_hospital_id IS NULL OR owner_tenant_id IS NOT NULL);

UPDATE auth_roles SET assignable_scope = 'PLATFORM', policy_locked = TRUE WHERE code = 'PLATFORM_ADMIN';
UPDATE auth_roles SET assignable_scope = 'TENANT', policy_locked = TRUE WHERE code = 'TENANT_SUPER_ADMIN';
UPDATE auth_roles SET assignable_scope = 'SELF', policy_locked = TRUE WHERE code = 'HEALTHCARE_USER_CONSUMER';

CREATE INDEX IF NOT EXISTS idx_auth_roles_owner ON auth_roles (owner_tenant_id, owner_hospital_id);

-- ------------------------------------------------------------------ overrides
CREATE TABLE IF NOT EXISTS auth_role_permission_overrides (
    id            UUID PRIMARY KEY,
    tenant_id     UUID         NOT NULL,
    hospital_id   UUID,
    role_id       UUID REFERENCES auth_roles (id),
    permission_id UUID         NOT NULL REFERENCES auth_permissions (id),
    decision      VARCHAR(10)  NOT NULL,
    reason        VARCHAR(500),
    created_at    TIMESTAMPTZ  NOT NULL,
    updated_at    TIMESTAMPTZ  NOT NULL,
    created_by    UUID,
    updated_by    UUID,
    version       BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT ck_override_decision CHECK (decision IN ('ALLOW', 'DENY')),
    CONSTRAINT ck_override_all_roles_deny_only CHECK (role_id IS NOT NULL OR decision = 'DENY')
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_role_permission_override_scope ON auth_role_permission_overrides (
    tenant_id,
    COALESCE(hospital_id, '00000000-0000-0000-0000-000000000000'::uuid),
    COALESCE(role_id, '00000000-0000-0000-0000-000000000000'::uuid),
    permission_id);
CREATE INDEX IF NOT EXISTS idx_role_permission_override_hospital
    ON auth_role_permission_overrides (tenant_id, hospital_id);
CREATE INDEX IF NOT EXISTS idx_role_permission_override_role ON auth_role_permission_overrides (role_id);
CREATE INDEX IF NOT EXISTS idx_role_permission_override_permission ON auth_role_permission_overrides (permission_id);

-- ------------------------------------------------------------------ delegation rules
-- tenant_id NULL + target TENANT   : what organisation administrators may decide (set by the Platform Admin)
-- tenant_id NULL + target HOSPITAL : the most hospital administrators may ever decide (Platform Admin)
-- tenant_id = T  + target HOSPITAL : an organisation's narrower limit for its hospitals (Tenant Super Admin)
-- No row = nothing may be decided at that level.
CREATE TABLE IF NOT EXISTS auth_permission_delegation_rules (
    id            UUID PRIMARY KEY,
    permission_id UUID        NOT NULL REFERENCES auth_permissions (id),
    tenant_id     UUID,
    target_scope  VARCHAR(20) NOT NULL,
    allow_grant   BOOLEAN     NOT NULL,
    allow_deny    BOOLEAN     NOT NULL,
    active        BOOLEAN     NOT NULL DEFAULT TRUE,
    created_at    TIMESTAMPTZ NOT NULL,
    updated_at    TIMESTAMPTZ NOT NULL,
    created_by    UUID,
    updated_by    UUID,
    version       BIGINT      NOT NULL DEFAULT 0,
    CONSTRAINT ck_delegation_target CHECK (target_scope IN ('TENANT', 'HOSPITAL')),
    CONSTRAINT ck_delegation_tenant_rule_targets_hospital CHECK (tenant_id IS NULL OR target_scope = 'HOSPITAL')
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_permission_delegation_rule ON auth_permission_delegation_rules (
    permission_id, COALESCE(tenant_id, '00000000-0000-0000-0000-000000000000'::uuid), target_scope);
CREATE INDEX IF NOT EXISTS idx_permission_delegation_tenant ON auth_permission_delegation_rules (tenant_id);

-- Initial delegation, reviewed against current behaviour: restricting (DENY) is always delegable for
-- non-protected permissions; granting (ALLOW) is delegable except for identity, access and platform modules,
-- which only the Platform Administrator may hand out. Organisation-level permissions are not delegated to
-- hospitals. Protected and self-service permissions get no rows.
INSERT INTO auth_permission_delegation_rules (id, permission_id, tenant_id, target_scope, allow_grant, allow_deny,
                                              active, created_at, updated_at, version)
SELECT gen_random_uuid(), p.id, NULL, t.target, p.module_code NOT IN ('AUTH', 'ACCESS', 'PLATFORM'), TRUE, TRUE,
       NOW(), NOW(), 0
FROM auth_permissions p
CROSS JOIN (VALUES ('TENANT'), ('HOSPITAL')) AS t(target)
WHERE p.status = 'ACTIVE'
  AND NOT p.protected_permission
  AND p.scope_type IN ('TENANT', 'HOSPITAL')
  AND (t.target = 'TENANT' OR p.scope_type = 'HOSPITAL')
  AND NOT EXISTS (SELECT 1 FROM auth_permission_delegation_rules d
                  WHERE d.permission_id = p.id AND d.tenant_id IS NULL AND d.target_scope = t.target);

-- ------------------------------------------------------------------ policy change audit
CREATE TABLE IF NOT EXISTS auth_permission_policy_audit (
    id              UUID PRIMARY KEY,
    actor_user_id   UUID,
    action          VARCHAR(40)  NOT NULL,
    permission_code VARCHAR(160),
    role_id         UUID,
    role_code       VARCHAR(100),
    scope_type      VARCHAR(20)  NOT NULL,
    tenant_id       UUID,
    hospital_id     UUID,
    previous_value  VARCHAR(20),
    new_value       VARCHAR(20),
    reason          VARCHAR(500),
    correlation_id  VARCHAR(100),
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_policy_audit_created ON auth_permission_policy_audit (created_at DESC);
CREATE INDEX IF NOT EXISTS idx_policy_audit_tenant ON auth_permission_policy_audit (tenant_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_policy_audit_hospital ON auth_permission_policy_audit (hospital_id, created_at DESC);
CREATE INDEX IF NOT EXISTS idx_policy_audit_role ON auth_permission_policy_audit (role_id, created_at DESC);

-- ------------------------------------------------------------------ authorization revisions
CREATE TABLE IF NOT EXISTS auth_authz_revisions (
    scope_key  VARCHAR(100) PRIMARY KEY,
    revision   BIGINT       NOT NULL,
    changed_at TIMESTAMPTZ  NOT NULL
);
CREATE INDEX IF NOT EXISTS idx_authz_revisions_changed ON auth_authz_revisions (changed_at);

CREATE OR REPLACE FUNCTION auth_bump_authz_revision(p_key TEXT) RETURNS VOID AS $$
    INSERT INTO auth_authz_revisions (scope_key, revision, changed_at)
    VALUES (p_key, 1, clock_timestamp())
    ON CONFLICT (scope_key) DO UPDATE
        SET revision = auth_authz_revisions.revision + 1, changed_at = clock_timestamp();
$$ LANGUAGE sql;

INSERT INTO auth_authz_revisions (scope_key, revision, changed_at) VALUES ('global', 1, clock_timestamp())
ON CONFLICT (scope_key) DO NOTHING;

CREATE OR REPLACE FUNCTION auth_authz_global_changed() RETURNS TRIGGER AS $$
BEGIN
    PERFORM auth_bump_authz_revision('global');
    RETURN NULL;
END $$ LANGUAGE plpgsql;

CREATE OR REPLACE FUNCTION auth_authz_override_changed() RETURNS TRIGGER AS $$
BEGIN
    IF TG_OP <> 'INSERT' THEN PERFORM auth_bump_authz_revision('tenant:' || OLD.tenant_id); END IF;
    IF TG_OP <> 'DELETE' AND (TG_OP = 'INSERT' OR NEW.tenant_id IS DISTINCT FROM OLD.tenant_id) THEN
        PERFORM auth_bump_authz_revision('tenant:' || NEW.tenant_id);
    END IF;
    RETURN NULL;
END $$ LANGUAGE plpgsql;

CREATE OR REPLACE FUNCTION auth_authz_delegation_changed() RETURNS TRIGGER AS $$
DECLARE t UUID;
BEGIN
    t := CASE WHEN TG_OP = 'DELETE' THEN OLD.tenant_id ELSE NEW.tenant_id END;
    IF t IS NULL THEN PERFORM auth_bump_authz_revision('global');
    ELSE PERFORM auth_bump_authz_revision('tenant:' || t); END IF;
    RETURN NULL;
END $$ LANGUAGE plpgsql;

CREATE OR REPLACE FUNCTION auth_authz_user_row_changed() RETURNS TRIGGER AS $$
BEGIN
    IF TG_OP <> 'INSERT' THEN PERFORM auth_bump_authz_revision('user:' || OLD.user_account_id); END IF;
    IF TG_OP <> 'DELETE' AND (TG_OP = 'INSERT' OR NEW.user_account_id IS DISTINCT FROM OLD.user_account_id) THEN
        PERFORM auth_bump_authz_revision('user:' || NEW.user_account_id);
    END IF;
    RETURN NULL;
END $$ LANGUAGE plpgsql;

CREATE OR REPLACE FUNCTION auth_authz_account_changed() RETURNS TRIGGER AS $$
BEGIN
    IF NEW.account_status IS DISTINCT FROM OLD.account_status
        OR NEW.organization_id IS DISTINCT FROM OLD.organization_id
        OR NEW.primary_hospital_id IS DISTINCT FROM OLD.primary_hospital_id
        OR NEW.prime_super_admin IS DISTINCT FROM OLD.prime_super_admin
        OR NEW.user_type IS DISTINCT FROM OLD.user_type
        OR NEW.web_access_enabled IS DISTINCT FROM OLD.web_access_enabled
        OR NEW.mobile_access_enabled IS DISTINCT FROM OLD.mobile_access_enabled THEN
        PERFORM auth_bump_authz_revision('user:' || NEW.id);
    END IF;
    RETURN NULL;
END $$ LANGUAGE plpgsql;

DROP TRIGGER IF EXISTS trg_authz_role_permissions ON auth_role_permissions;
CREATE TRIGGER trg_authz_role_permissions AFTER INSERT OR UPDATE OR DELETE ON auth_role_permissions
    FOR EACH STATEMENT EXECUTE FUNCTION auth_authz_global_changed();
DROP TRIGGER IF EXISTS trg_authz_roles ON auth_roles;
CREATE TRIGGER trg_authz_roles AFTER INSERT OR UPDATE OR DELETE ON auth_roles
    FOR EACH STATEMENT EXECUTE FUNCTION auth_authz_global_changed();
DROP TRIGGER IF EXISTS trg_authz_permissions ON auth_permissions;
CREATE TRIGGER trg_authz_permissions AFTER INSERT OR UPDATE OR DELETE ON auth_permissions
    FOR EACH STATEMENT EXECUTE FUNCTION auth_authz_global_changed();
DROP TRIGGER IF EXISTS trg_authz_overrides ON auth_role_permission_overrides;
CREATE TRIGGER trg_authz_overrides AFTER INSERT OR UPDATE OR DELETE ON auth_role_permission_overrides
    FOR EACH ROW EXECUTE FUNCTION auth_authz_override_changed();
DROP TRIGGER IF EXISTS trg_authz_delegation ON auth_permission_delegation_rules;
CREATE TRIGGER trg_authz_delegation AFTER INSERT OR UPDATE OR DELETE ON auth_permission_delegation_rules
    FOR EACH ROW EXECUTE FUNCTION auth_authz_delegation_changed();
DROP TRIGGER IF EXISTS trg_authz_assignments ON auth_user_role_assignments;
CREATE TRIGGER trg_authz_assignments AFTER INSERT OR UPDATE OR DELETE ON auth_user_role_assignments
    FOR EACH ROW EXECUTE FUNCTION auth_authz_user_row_changed();
DROP TRIGGER IF EXISTS trg_authz_staff_grants ON auth_staff_authority_grants;
CREATE TRIGGER trg_authz_staff_grants AFTER INSERT OR UPDATE OR DELETE ON auth_staff_authority_grants
    FOR EACH ROW EXECUTE FUNCTION auth_authz_user_row_changed();
DROP TRIGGER IF EXISTS trg_authz_accounts ON auth_user_accounts;
CREATE TRIGGER trg_authz_accounts AFTER UPDATE ON auth_user_accounts
    FOR EACH ROW EXECUTE FUNCTION auth_authz_account_changed();

-- Assignment lookups by role for impact previews, and of time-limited assignments.
CREATE INDEX IF NOT EXISTS idx_assignment_role_status ON auth_user_role_assignments (role_id, status);
CREATE INDEX IF NOT EXISTS idx_assignment_hospital ON auth_user_role_assignments (hospital_id) WHERE hospital_id IS NOT NULL;
