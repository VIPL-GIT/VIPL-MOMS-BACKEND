-- Organisation subscriptions and hospital licences (4 Dec 2026).
--
-- Platform administrator -> organisation (tenants) -> subscription (tenant_subscriptions, extended) -> purchased
-- hospital licences (subscription_hospital_licenses, one row per licence) -> allocation to a hospital
-- (hospital_license_allocations, history kept for ever) -> hospital (hospital-service).
--
-- Plans, prices, periods, licence counts and features are data, edited in the portal; nothing is hard-coded.
-- The rows existing in tenant_subscriptions before this version were free-form notes: they stay untouched with
-- licensing_managed = FALSE and play no part in licensing.
-- These tables live in the tenant-service database; hospital-service's own hospital_licenses table holds regulatory
-- licences (fire, pharmacy...) and is unrelated.

-- Product modules a plan can include. The codes are fixed by the software (each module checks its own code); names
-- and descriptions are editable.
CREATE TABLE licensing_features (
    code         VARCHAR(60) PRIMARY KEY,
    name         VARCHAR(150) NOT NULL,
    description  VARCHAR(500),
    category     VARCHAR(20) NOT NULL,      -- CARE (patient care, never stopped by expiry) or ADMIN
    display_order INTEGER NOT NULL DEFAULT 0,
    CONSTRAINT ck_licensing_feature_category CHECK (category IN ('CARE', 'ADMIN', 'CHANNEL'))
);

INSERT INTO licensing_features (code, name, description, category, display_order) VALUES
 ('OPD_APPOINTMENTS',   'OPD and appointments',          'Outpatient registration queue, appointments and consultations.', 'CARE', 10),
 ('IPD_BEDS',           'IPD and bed management',        'Admissions, wards, beds, nursing and discharge.',                 'CARE', 20),
 ('EMERGENCY',          'Emergency department',          'Emergency registration and triage.',                              'CARE', 30),
 ('LABORATORY',         'Laboratory',                    'Lab orders, samples, results and reports.',                       'CARE', 40),
 ('RADIOLOGY',          'Radiology',                     'Imaging orders and reports.',                                     'CARE', 50),
 ('PHARMACY',           'Pharmacy',                      'Dispensing, stock and medicine sales.',                           'CARE', 60),
 ('BILLING',            'Billing',                       'Charges, invoices, payments, refunds and claims.',                'ADMIN', 70),
 ('INVENTORY',          'Inventory and procurement',     'Stores, requisitions and purchase orders.',                       'ADMIN', 80),
 ('PATIENT_WEB_PORTAL', 'Patient web portal',            'Patients see their records in the web browser.',                  'CHANNEL', 90),
 ('PATIENT_MOBILE_APP', 'Patient mobile app (Swastya)',  'Patients see their records in the Swastya app.',                  'CHANNEL', 100),
 ('STAFF_MOBILE_APP',   'Staff mobile app (MOMS Staff)', 'Staff work from the MOMS Staff app.',                             'CHANNEL', 110),
 ('ABDM',               'ABDM integration',              'ABHA verification and health information exchange.',             'ADMIN', 120),
 ('AI_CLINICAL',        'AI-assisted clinical features', 'Reserved for AI-assisted features (none enabled yet).',          'ADMIN', 130),
 ('ADVANCED_ANALYTICS', 'Advanced analytics and reports','Management reports and analytics.',                               'ADMIN', 140),
 ('INTEGRATIONS',       'Third-party integrations',      'Webhooks and external system integrations.',                      'ADMIN', 150);

CREATE TABLE subscription_plans (
    id                       UUID PRIMARY KEY,
    plan_code                VARCHAR(60)  NOT NULL,
    plan_name                VARCHAR(150) NOT NULL,
    description              VARCHAR(1000),
    billing_period           VARCHAR(20)  NOT NULL,
    custom_period_days       INTEGER,
    default_hospital_licenses INTEGER     NOT NULL DEFAULT 1,
    price_per_hospital       NUMERIC(14, 2) NOT NULL DEFAULT 0,
    base_price               NUMERIC(14, 2) NOT NULL DEFAULT 0,
    currency                 VARCHAR(10)  NOT NULL DEFAULT 'INR',
    tax_percent              NUMERIC(5, 2) NOT NULL DEFAULT 0,
    trial_days               INTEGER      NOT NULL DEFAULT 0,
    grace_days               INTEGER      NOT NULL DEFAULT 15,
    after_expiry_policy      VARCHAR(30)  NOT NULL DEFAULT 'RESTRICT_ADMIN',
    active                   BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at               TIMESTAMPTZ  NOT NULL,
    updated_at               TIMESTAMPTZ  NOT NULL,
    created_by               UUID,
    updated_by               UUID,
    version                  BIGINT       NOT NULL DEFAULT 0,
    CONSTRAINT uk_subscription_plan_code UNIQUE (plan_code),
    CONSTRAINT ck_plan_period CHECK (billing_period IN ('MONTHLY', 'QUARTERLY', 'HALF_YEARLY', 'ANNUAL', 'CUSTOM')),
    CONSTRAINT ck_plan_custom_days CHECK (billing_period <> 'CUSTOM' OR custom_period_days > 0),
    CONSTRAINT ck_plan_numbers CHECK (default_hospital_licenses >= 0 AND price_per_hospital >= 0 AND base_price >= 0
        AND tax_percent >= 0 AND tax_percent <= 100 AND trial_days >= 0 AND grace_days >= 0),
    CONSTRAINT ck_plan_policy CHECK (after_expiry_policy IN ('WARN_ONLY', 'RESTRICT_ADMIN'))
);

CREATE TABLE subscription_plan_features (
    id           UUID PRIMARY KEY,
    plan_id      UUID NOT NULL REFERENCES subscription_plans (id),
    feature_code VARCHAR(60) NOT NULL REFERENCES licensing_features (code),
    created_at   TIMESTAMPTZ NOT NULL,
    created_by   UUID,
    CONSTRAINT uk_plan_feature UNIQUE (plan_id, feature_code)
);

-- The organisation's subscription contract: the existing table, extended.
ALTER TABLE tenant_subscriptions
    ADD COLUMN licensing_managed     BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN plan_id               UUID REFERENCES subscription_plans (id),
    ADD COLUMN purchased_licenses    INTEGER,
    ADD COLUMN billing_period        VARCHAR(20),
    ADD COLUMN custom_period_days    INTEGER,
    ADD COLUMN trial                 BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN grace_days            INTEGER,
    ADD COLUMN after_expiry_policy   VARCHAR(30),
    ADD COLUMN price_per_hospital    NUMERIC(14, 2),
    ADD COLUMN base_price            NUMERIC(14, 2),
    ADD COLUMN currency              VARCHAR(10),
    ADD COLUMN tax_percent           NUMERIC(5, 2),
    ADD COLUMN discount_percent      NUMERIC(5, 2),
    ADD COLUMN purchase_reference    VARCHAR(120),
    ADD COLUMN status_reason         VARCHAR(500),
    ADD COLUMN legacy                BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN last_reminder_days    INTEGER;
ALTER TABLE tenant_subscriptions ADD CONSTRAINT ck_subscription_licensed_numbers CHECK (NOT licensing_managed OR (
    purchased_licenses >= 0 AND grace_days >= 0 AND ends_on IS NOT NULL AND ends_on >= starts_on
    AND coalesce(discount_percent, 0) BETWEEN 0 AND 100 AND coalesce(tax_percent, 0) BETWEEN 0 AND 100));
-- One current licensing subscription per organisation (renewals and upgrades change it; history is kept apart).
CREATE UNIQUE INDEX ux_tenant_current_licensing_subscription ON tenant_subscriptions (tenant_id)
    WHERE licensing_managed AND status <> 'CANCELLED';

-- Features the organisation has purchased (copied from the plan, then adjustable by the platform administrator).
CREATE TABLE organisation_subscription_features (
    id              UUID PRIMARY KEY,
    subscription_id UUID NOT NULL REFERENCES tenant_subscriptions (id),
    tenant_id       UUID NOT NULL REFERENCES tenants (id),
    feature_code    VARCHAR(60) NOT NULL REFERENCES licensing_features (code),
    created_at      TIMESTAMPTZ NOT NULL,
    created_by      UUID,
    CONSTRAINT uk_subscription_feature UNIQUE (subscription_id, feature_code)
);
CREATE INDEX ix_subscription_feature_tenant ON organisation_subscription_features (tenant_id);

-- One row per purchased hospital licence. A reduction revokes AVAILABLE rows (never deletes them).
CREATE TABLE subscription_hospital_licenses (
    id              UUID PRIMARY KEY,
    tenant_id       UUID NOT NULL REFERENCES tenants (id),
    subscription_id UUID NOT NULL REFERENCES tenant_subscriptions (id),
    license_number  INTEGER NOT NULL,
    status          VARCHAR(20) NOT NULL,
    hospital_id     UUID,
    allocated_at    TIMESTAMPTZ,
    created_at      TIMESTAMPTZ NOT NULL,
    updated_at      TIMESTAMPTZ NOT NULL,
    version         BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uk_subscription_license_number UNIQUE (subscription_id, license_number),
    CONSTRAINT ck_hospital_license_status CHECK (status IN ('AVAILABLE', 'ALLOCATED', 'SUSPENDED', 'EXPIRED', 'REVOKED')),
    CONSTRAINT ck_hospital_license_holder CHECK ((status IN ('ALLOCATED', 'SUSPENDED', 'EXPIRED')) = (hospital_id IS NOT NULL)
        OR (status = 'REVOKED' AND hospital_id IS NULL))
);
-- A hospital holds at most one licence.
CREATE UNIQUE INDEX ux_hospital_holds_one_license ON subscription_hospital_licenses (hospital_id) WHERE hospital_id IS NOT NULL;
CREATE INDEX ix_hospital_license_free ON subscription_hospital_licenses (subscription_id, license_number) WHERE status = 'AVAILABLE';
CREATE INDEX ix_hospital_license_tenant ON subscription_hospital_licenses (tenant_id, status);

-- Every allocation of a licence to a hospital, kept after release.
CREATE TABLE hospital_license_allocations (
    id               UUID PRIMARY KEY,
    tenant_id        UUID NOT NULL REFERENCES tenants (id),
    subscription_id  UUID NOT NULL REFERENCES tenant_subscriptions (id),
    license_id       UUID NOT NULL REFERENCES subscription_hospital_licenses (id),
    hospital_id      UUID NOT NULL,
    hospital_name    VARCHAR(250),
    idempotency_key  VARCHAR(120) NOT NULL,
    allocated_at     TIMESTAMPTZ NOT NULL,
    allocated_by     UUID,
    allocated_by_name VARCHAR(200),
    released_at      TIMESTAMPTZ,
    released_by      UUID,
    released_by_name VARCHAR(200),
    release_reason   VARCHAR(500),
    CONSTRAINT uk_allocation_idempotency UNIQUE (idempotency_key)
);
CREATE UNIQUE INDEX ux_allocation_current ON hospital_license_allocations (hospital_id) WHERE released_at IS NULL;
CREATE INDEX ix_allocation_tenant ON hospital_license_allocations (tenant_id, allocated_at DESC);

-- What happened to a subscription and its licences, in order. Also the audit trail of licensing.
CREATE TABLE license_transactions (
    id              UUID PRIMARY KEY,
    tenant_id       UUID NOT NULL,
    subscription_id UUID,
    transaction_type VARCHAR(40) NOT NULL,
    quantity_before INTEGER,
    quantity_after  INTEGER,
    hospital_id     UUID,
    reference       VARCHAR(120),
    note            VARCHAR(1000),
    actor_id        UUID,
    actor_name      VARCHAR(200),
    created_at      TIMESTAMPTZ NOT NULL
);
CREATE INDEX ix_license_transactions_tenant ON license_transactions (tenant_id, created_at DESC);
CREATE INDEX ix_license_transactions_subscription ON license_transactions (subscription_id, created_at DESC);

CREATE TABLE license_status_history (
    id          UUID PRIMARY KEY,
    tenant_id   UUID NOT NULL,
    entity_type VARCHAR(20) NOT NULL,   -- SUBSCRIPTION or LICENSE
    entity_id   UUID NOT NULL,
    from_status VARCHAR(20),
    to_status   VARCHAR(20) NOT NULL,
    reason      VARCHAR(500),
    actor_id    UUID,
    actor_name  VARCHAR(200),
    changed_at  TIMESTAMPTZ NOT NULL
);
CREATE INDEX ix_license_status_history ON license_status_history (entity_id, changed_at DESC);
CREATE INDEX ix_license_status_history_tenant ON license_status_history (tenant_id, changed_at DESC);

CREATE TABLE subscription_payments (
    id                UUID PRIMARY KEY,
    tenant_id         UUID NOT NULL REFERENCES tenants (id),
    subscription_id   UUID NOT NULL REFERENCES tenant_subscriptions (id),
    amount            NUMERIC(14, 2) NOT NULL,
    tax_amount        NUMERIC(14, 2) NOT NULL DEFAULT 0,
    currency          VARCHAR(10) NOT NULL,
    paid_on           DATE NOT NULL,
    payment_method    VARCHAR(40),
    payment_reference VARCHAR(120) NOT NULL,
    invoice_reference VARCHAR(120),
    note              VARCHAR(500),
    recorded_by       UUID,
    recorded_by_name  VARCHAR(200),
    created_at        TIMESTAMPTZ NOT NULL,
    CONSTRAINT ck_subscription_payment_amount CHECK (amount > 0 AND tax_amount >= 0),
    CONSTRAINT uk_subscription_payment_reference UNIQUE (tenant_id, payment_reference)
);
CREATE INDEX ix_subscription_payments_paid ON subscription_payments (paid_on DESC);

CREATE TABLE subscription_renewals (
    id                 UUID PRIMARY KEY,
    tenant_id          UUID NOT NULL REFERENCES tenants (id),
    subscription_id    UUID NOT NULL REFERENCES tenant_subscriptions (id),
    renewal_type       VARCHAR(20) NOT NULL,      -- RENEWAL or UPGRADE
    previous_ends_on   DATE,
    new_ends_on        DATE NOT NULL,
    previous_plan_id   UUID,
    new_plan_id        UUID,
    licenses_before    INTEGER,
    licenses_after     INTEGER,
    payment_id         UUID REFERENCES subscription_payments (id),
    note               VARCHAR(500),
    renewed_by         UUID,
    renewed_by_name    VARCHAR(200),
    renewed_at         TIMESTAMPTZ NOT NULL
);
CREATE INDEX ix_subscription_renewals_subscription ON subscription_renewals (subscription_id, renewed_at DESC);

-- Organisation administrators ask for more licences, a renewal or an upgrade; the platform administrator decides.
CREATE TABLE license_requests (
    id                 UUID PRIMARY KEY,
    tenant_id          UUID NOT NULL REFERENCES tenants (id),
    subscription_id    UUID REFERENCES tenant_subscriptions (id),
    request_type       VARCHAR(30) NOT NULL,
    requested_licenses INTEGER,
    requested_plan_id  UUID REFERENCES subscription_plans (id),
    message            VARCHAR(1000),
    status             VARCHAR(20) NOT NULL,
    requested_by       UUID NOT NULL,
    requested_by_name  VARCHAR(200),
    requested_at       TIMESTAMPTZ NOT NULL,
    decided_by         UUID,
    decided_by_name    VARCHAR(200),
    decided_at         TIMESTAMPTZ,
    decision_note      VARCHAR(1000),
    version            BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_license_request_type CHECK (request_type IN ('ADDITIONAL_LICENSES', 'RENEWAL', 'UPGRADE')),
    CONSTRAINT ck_license_request_status CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'CANCELLED')),
    CONSTRAINT ck_license_request_quantity CHECK (requested_licenses IS NULL OR requested_licenses > 0)
);
CREATE INDEX ix_license_requests_pending ON license_requests (status, requested_at);
CREATE INDEX ix_license_requests_tenant ON license_requests (tenant_id, requested_at DESC);

-- Platform-wide licensing settings (expiry reminder days and so on).
CREATE TABLE licensing_settings (
    setting_key   VARCHAR(80) PRIMARY KEY,
    setting_value VARCHAR(500) NOT NULL,
    description   VARCHAR(500),
    updated_at    TIMESTAMPTZ NOT NULL,
    updated_by    UUID
);
INSERT INTO licensing_settings (setting_key, setting_value, description, updated_at) VALUES
 ('expiry_reminder_days', '60,30,15,7,1', 'Days before expiry when organisation administrators are reminded (comma separated).', now()),
 ('legacy_term_months', '12', 'Validity of the Legacy subscription given to organisations that existed before licensing.', now());

-- Organisations licensed by the one-time legacy migration. Never migrated twice, even after a rollback.
CREATE TABLE licensing_migration_runs (
    tenant_id       UUID PRIMARY KEY REFERENCES tenants (id),
    subscription_id UUID REFERENCES tenant_subscriptions (id),
    hospitals       INTEGER NOT NULL,
    migrated_at     TIMESTAMPTZ NOT NULL,
    rolled_back_at  TIMESTAMPTZ,
    rolled_back_by  UUID,
    rollback_reason VARCHAR(500)
);

-- The Legacy plan for organisations that existed before licensing (all features; price 0; 12 months).
INSERT INTO subscription_plans (id, plan_code, plan_name, description, billing_period, default_hospital_licenses,
                                grace_days, after_expiry_policy, active, created_at, updated_at)
VALUES ('00000000-0000-0000-0000-00000000a001', 'LEGACY', 'Legacy (before licensing)',
        'Given automatically to organisations that existed before hospital licensing: one licence per existing hospital, all features. Replace or renew it before it ends.',
        'ANNUAL', 0, 30, 'RESTRICT_ADMIN', FALSE, now(), now());
INSERT INTO subscription_plan_features (id, plan_id, feature_code, created_at)
SELECT gen_random_uuid(), '00000000-0000-0000-0000-00000000a001', code, now() FROM licensing_features;
