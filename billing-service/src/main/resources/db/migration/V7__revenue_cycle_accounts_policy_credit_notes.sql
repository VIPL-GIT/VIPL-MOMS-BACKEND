-- Phase 24: revenue cycle. Billing accounts per visit, hospital billing policy, tax rules, credit notes, deposit
-- refunds, discount approvals, payer split, payment reconciliation and stored financial documents.
-- Existing charges, invoices and deposits are attached to accounts by the backfill at the end (no data is changed
-- other than the new columns).

-- ------------------------------------------------------------------ hospital billing policy

CREATE TABLE billing_policies (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    room_billing_mode VARCHAR(20) NOT NULL DEFAULT 'CALENDAR_DAY',
    checkout_cutoff TIME NOT NULL DEFAULT '12:00',
    grace_minutes INT NOT NULL DEFAULT 60,
    partial_period_rule VARCHAR(10) NOT NULL DEFAULT 'FULL',
    half_day_hours INT NOT NULL DEFAULT 6,
    same_day_transfer_rule VARCHAR(20) NOT NULL DEFAULT 'HIGHER_TARIFF',
    lab_charge_point VARCHAR(12) NOT NULL DEFAULT 'ORDER',
    radiology_charge_point VARCHAR(12) NOT NULL DEFAULT 'ORDER',
    cashier_discount_limit_percent NUMERIC(5,2) NOT NULL DEFAULT 10,
    supervisor_discount_limit_percent NUMERIC(5,2) NOT NULL DEFAULT 50,
    supply_state VARCHAR(60),
    gstin VARCHAR(15),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uk_billing_policies_hospital UNIQUE (tenant_id, hospital_id),
    CONSTRAINT ck_billing_policies_mode CHECK (room_billing_mode IN ('CALENDAR_DAY', 'TWENTY_FOUR_HOUR')),
    CONSTRAINT ck_billing_policies_grace CHECK (grace_minutes BETWEEN 0 AND 720),
    CONSTRAINT ck_billing_policies_partial CHECK (partial_period_rule IN ('FULL', 'HALF')),
    CONSTRAINT ck_billing_policies_half_day CHECK (half_day_hours BETWEEN 1 AND 23),
    CONSTRAINT ck_billing_policies_transfer CHECK (same_day_transfer_rule IN ('HIGHER_TARIFF', 'LONGEST_STAY', 'END_OF_PERIOD')),
    CONSTRAINT ck_billing_policies_lab CHECK (lab_charge_point IN ('ORDER', 'PERFORMED')),
    CONSTRAINT ck_billing_policies_radiology CHECK (radiology_charge_point IN ('ORDER', 'PERFORMED')),
    CONSTRAINT ck_billing_policies_discounts CHECK (cashier_discount_limit_percent BETWEEN 0 AND 100
        AND supervisor_discount_limit_percent BETWEEN cashier_discount_limit_percent AND 100)
);

CREATE TABLE billing_policy_changes (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    changed_by UUID,
    changed_by_name VARCHAR(200),
    changed_at TIMESTAMPTZ NOT NULL,
    reason VARCHAR(500) NOT NULL,
    before_value TEXT,
    after_value TEXT NOT NULL
);
CREATE INDEX idx_billing_policy_changes ON billing_policy_changes (tenant_id, hospital_id, changed_at);

-- ------------------------------------------------------------------ tax rules

-- A rule overrides the catalogue GST % for matching charges. tenant_id NULL = platform default; a hospital rule wins
-- over a tenant rule, which wins over the platform default.
CREATE TABLE tax_rules (
    id UUID PRIMARY KEY,
    tenant_id UUID,
    hospital_id UUID,
    name VARCHAR(200) NOT NULL,
    charge_category VARCHAR(40) NOT NULL,
    min_unit_price_exclusive NUMERIC(12,2),
    rate_percent NUMERIC(5,2) NOT NULL,
    hsn_sac_code VARCHAR(12),
    exclude_tariff_classes VARCHAR(300),
    exclude_ward_types VARCHAR(300),
    effective_from DATE NOT NULL,
    effective_to DATE,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    legal_reference VARCHAR(500),
    review_note VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_tax_rules_rate CHECK (rate_percent BETWEEN 0 AND 40),
    CONSTRAINT ck_tax_rules_dates CHECK (effective_to IS NULL OR effective_to >= effective_from),
    CONSTRAINT ck_tax_rules_status CHECK (status IN ('ACTIVE', 'INACTIVE')),
    CONSTRAINT ck_tax_rules_scope CHECK (hospital_id IS NULL OR tenant_id IS NOT NULL)
);
CREATE INDEX idx_tax_rules_lookup ON tax_rules (charge_category, status);

-- Platform default, verified against the CBIC notification text on 30 Nov 2026; to be confirmed by the hospital's
-- tax advisor before go-live (it is configuration, not a certification).
INSERT INTO tax_rules (id, tenant_id, hospital_id, name, charge_category, min_unit_price_exclusive, rate_percent, hsn_sac_code,
                       exclude_tariff_classes, exclude_ward_types, effective_from, status, legal_reference, review_note,
                       created_at, updated_at, version)
VALUES (gen_random_uuid(), NULL, NULL, 'GST on room rent above Rs. 5,000 per day (non-ICU)', 'BED_CHARGE', 5000.00, 5.00, '9993',
        'ICU', 'ICU,NICU,PICU', DATE '2022-07-18', 'ACTIVE',
        'Entry 74 of Notification 12/2017-Central Tax (Rate), proviso inserted by Notification 04/2022-Central Tax (Rate), effective 18-07-2022',
        'Configuration assumption for qualified review: rooms other than ICU/CCU/ICCU/NICU with a charge above Rs. 5,000 per day are taxed at 5% (no ITC); HDU is not excluded by default.',
        NOW(), NOW(), 0);

-- ------------------------------------------------------------------ billing accounts

CREATE TABLE billing_accounts (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    account_number VARCHAR(40) NOT NULL,
    account_type VARCHAR(20) NOT NULL,
    visit_key VARCHAR(120) NOT NULL,
    patient_id UUID NOT NULL,
    patient_name VARCHAR(200) NOT NULL,
    patient_uhid VARCHAR(30),
    encounter_id UUID,
    admission_id UUID,
    appointment_id UUID,
    status VARCHAR(20) NOT NULL DEFAULT 'OPEN',
    opened_at TIMESTAMPTZ NOT NULL,
    currency VARCHAR(3) NOT NULL DEFAULT 'INR',
    payer_type VARCHAR(30) NOT NULL DEFAULT 'SELF',
    payer_name VARCHAR(200),
    payer_policy_number VARCHAR(100),
    payer_member_id VARCHAR(100),
    payer_preauth_number VARCHAR(100),
    payer_tariff_class VARCHAR(40),
    payer_coverage_limit NUMERIC(14,2),
    payer_copay_percent NUMERIC(5,2),
    payer_deductible NUMERIC(14,2),
    payer_excluded_categories VARCHAR(300),
    payer_notes VARCHAR(1000),
    payer_updated_at TIMESTAMPTZ,
    payer_updated_by UUID,
    room_policy VARCHAR(1000),
    room_charges_through TIMESTAMPTZ,
    settled_at TIMESTAMPTZ,
    settled_by UUID,
    settled_by_name VARCHAR(200),
    settlement_note VARCHAR(1000),
    settlement_count INT NOT NULL DEFAULT 0,
    late_charge_pending BOOLEAN NOT NULL DEFAULT FALSE,
    merged_into_id UUID REFERENCES billing_accounts(id),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uk_billing_accounts_visit UNIQUE (tenant_id, hospital_id, visit_key),
    CONSTRAINT uk_billing_accounts_number UNIQUE (tenant_id, hospital_id, account_number),
    CONSTRAINT ck_billing_accounts_type CHECK (account_type IN ('OPD', 'IPD', 'EMERGENCY', 'WALK_IN')),
    CONSTRAINT ck_billing_accounts_status CHECK (status IN ('OPEN', 'SETTLED', 'MERGED', 'CANCELLED')),
    CONSTRAINT ck_billing_accounts_payer CHECK (payer_type IN ('SELF', 'INSURANCE', 'TPA', 'CORPORATE', 'GOVERNMENT_SCHEME', 'OTHER')),
    CONSTRAINT ck_billing_accounts_copay CHECK (payer_copay_percent IS NULL OR payer_copay_percent BETWEEN 0 AND 100),
    CONSTRAINT ck_billing_accounts_limits CHECK ((payer_coverage_limit IS NULL OR payer_coverage_limit >= 0)
        AND (payer_deductible IS NULL OR payer_deductible >= 0)),
    CONSTRAINT ck_billing_accounts_ipd CHECK (account_type <> 'IPD' OR admission_id IS NOT NULL)
);
CREATE INDEX idx_billing_accounts_scope ON billing_accounts (tenant_id, hospital_id, status, account_type);
CREATE INDEX idx_billing_accounts_patient ON billing_accounts (tenant_id, hospital_id, patient_id);
CREATE INDEX idx_billing_accounts_admission ON billing_accounts (admission_id) WHERE admission_id IS NOT NULL;
CREATE INDEX idx_billing_accounts_encounter ON billing_accounts (encounter_id) WHERE encounter_id IS NOT NULL;
CREATE INDEX idx_billing_accounts_recent ON billing_accounts (tenant_id, hospital_id, opened_at, id);
CREATE INDEX idx_billing_accounts_name_trgm ON billing_accounts USING gin (lower(patient_name) gin_trgm_ops);

-- Financial history of an account, append-only like the ledger.
CREATE TABLE billing_account_events (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    account_id UUID NOT NULL REFERENCES billing_accounts(id),
    event_type VARCHAR(60) NOT NULL,
    detail VARCHAR(1000),
    amount NUMERIC(14,2),
    reference_type VARCHAR(40),
    reference_id UUID,
    actor_id UUID,
    actor_name VARCHAR(200),
    occurred_at TIMESTAMPTZ NOT NULL
);
CREATE INDEX idx_billing_account_events ON billing_account_events (account_id, occurred_at);
CREATE TRIGGER trg_billing_account_events_no_update BEFORE UPDATE OR DELETE ON billing_account_events
    FOR EACH ROW EXECUTE FUNCTION ledger_entries_append_only();

-- ------------------------------------------------------------------ charges

ALTER TABLE charges ADD COLUMN account_id UUID REFERENCES billing_accounts(id);
ALTER TABLE charges ADD COLUMN tariff_class VARCHAR(40);
ALTER TABLE charges ADD COLUMN price_source VARCHAR(60);
ALTER TABLE charges ADD COLUMN price_date DATE;
ALTER TABLE charges ADD COLUMN tax_basis VARCHAR(80);
ALTER TABLE charges ADD COLUMN period_start TIMESTAMPTZ;
ALTER TABLE charges ADD COLUMN period_end TIMESTAMPTZ;
ALTER TABLE charges ADD COLUMN credits_charge_id UUID REFERENCES charges(id);
ALTER TABLE charges ADD COLUMN credit_note_id UUID;
ALTER TABLE charges ADD COLUMN manual_reason VARCHAR(500);
ALTER TABLE charges ADD COLUMN confirmed_at TIMESTAMPTZ;
ALTER TABLE charges DROP CONSTRAINT ck_charges_status;
ALTER TABLE charges ADD CONSTRAINT ck_charges_status CHECK (status IN ('PENDING', 'UNBILLED', 'BILLED', 'CANCELLED'));
CREATE INDEX idx_charges_account ON charges (account_id, status);
CREATE INDEX idx_charges_credits ON charges (credits_charge_id) WHERE credits_charge_id IS NOT NULL;

-- A department may confirm that a service was performed before its charge arrives (different services, separate
-- outbox relays): the confirmation is kept and applied when the charge comes in.
CREATE TABLE charge_confirmations (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    source_type VARCHAR(40) NOT NULL,
    source_id UUID NOT NULL,
    performed_at TIMESTAMPTZ NOT NULL,
    received_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT uk_charge_confirmations UNIQUE (tenant_id, hospital_id, source_type, source_id)
);

-- ------------------------------------------------------------------ invoices

ALTER TABLE invoices ADD COLUMN account_id UUID REFERENCES billing_accounts(id);
ALTER TABLE invoices ADD COLUMN payer_amount NUMERIC(14,2) NOT NULL DEFAULT 0;
ALTER TABLE invoices ADD COLUMN patient_amount NUMERIC(14,2);
ALTER TABLE invoices ADD COLUMN payer_settled_amount NUMERIC(14,2) NOT NULL DEFAULT 0;
ALTER TABLE invoices ADD COLUMN credit_amount NUMERIC(14,2) NOT NULL DEFAULT 0;
ALTER TABLE invoices ADD COLUMN cgst_amount NUMERIC(14,2) NOT NULL DEFAULT 0;
ALTER TABLE invoices ADD COLUMN sgst_amount NUMERIC(14,2) NOT NULL DEFAULT 0;
ALTER TABLE invoices ADD COLUMN igst_amount NUMERIC(14,2) NOT NULL DEFAULT 0;
ALTER TABLE invoices ADD COLUMN discount_status VARCHAR(20) NOT NULL DEFAULT 'NONE';
ALTER TABLE invoices ADD COLUMN discount_percent NUMERIC(6,2);
ALTER TABLE invoices ADD COLUMN discount_requested_amount NUMERIC(14,2);
ALTER TABLE invoices ADD COLUMN discount_requested_reason VARCHAR(500);
ALTER TABLE invoices ADD COLUMN discount_requested_by UUID;
ALTER TABLE invoices ADD COLUMN discount_requested_at TIMESTAMPTZ;
ALTER TABLE invoices ADD COLUMN discount_approved_at TIMESTAMPTZ;
ALTER TABLE invoices ADD COLUMN discount_approval_permission VARCHAR(80);
ALTER TABLE invoices ADD COLUMN discount_rejection_reason VARCHAR(500);
ALTER TABLE invoices ADD COLUMN final_bill BOOLEAN NOT NULL DEFAULT FALSE;
UPDATE invoices SET patient_amount = total_amount WHERE patient_amount IS NULL;
UPDATE invoices SET discount_status = 'APPROVED' WHERE discount_amount > 0;
ALTER TABLE invoices ALTER COLUMN patient_amount SET NOT NULL;
ALTER TABLE invoices ALTER COLUMN patient_amount SET DEFAULT 0;
ALTER TABLE invoices DROP CONSTRAINT ck_invoices_payer_type;
ALTER TABLE invoices ADD CONSTRAINT ck_invoices_payer_type CHECK (payer_type IN ('SELF', 'INSURANCE', 'TPA', 'CORPORATE', 'GOVERNMENT_SCHEME', 'OTHER'));
ALTER TABLE invoices ADD CONSTRAINT ck_invoices_discount_status CHECK (discount_status IN ('NONE', 'PENDING', 'APPROVED', 'REJECTED'));
ALTER TABLE invoices ADD CONSTRAINT ck_invoices_payer_split CHECK (payer_amount >= 0 AND patient_amount >= 0
    AND payer_settled_amount >= 0 AND credit_amount >= 0 AND credit_amount <= total_amount);
CREATE INDEX idx_invoices_account ON invoices (account_id);

ALTER TABLE invoice_lines ADD COLUMN discount_amount NUMERIC(14,2) NOT NULL DEFAULT 0;
ALTER TABLE invoice_lines ADD COLUMN final_tax_amount NUMERIC(14,2);
ALTER TABLE invoice_lines ADD COLUMN final_net_amount NUMERIC(14,2);
UPDATE invoice_lines SET final_tax_amount = tax_amount, final_net_amount = net_amount WHERE final_net_amount IS NULL;

-- ------------------------------------------------------------------ credit notes

CREATE TABLE credit_notes (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    credit_note_number VARCHAR(30) NOT NULL,
    account_id UUID NOT NULL REFERENCES billing_accounts(id),
    invoice_id UUID NOT NULL REFERENCES invoices(id),
    patient_id UUID NOT NULL,
    amount NUMERIC(14,2) NOT NULL,
    reason VARCHAR(500) NOT NULL,
    issued_by UUID,
    issued_by_name VARCHAR(200),
    issued_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uk_credit_notes_number UNIQUE (tenant_id, hospital_id, credit_note_number),
    CONSTRAINT ck_credit_notes_amount CHECK (amount > 0)
);
CREATE INDEX idx_credit_notes_account ON credit_notes (account_id);
CREATE INDEX idx_credit_notes_invoice ON credit_notes (invoice_id);

CREATE TABLE credit_note_lines (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    credit_note_id UUID NOT NULL REFERENCES credit_notes(id),
    charge_id UUID NOT NULL REFERENCES charges(id),
    original_charge_id UUID REFERENCES charges(id),
    description VARCHAR(300) NOT NULL,
    amount NUMERIC(14,2) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uk_credit_note_lines_charge UNIQUE (charge_id)
);
ALTER TABLE charges ADD CONSTRAINT fk_charges_credit_note FOREIGN KEY (credit_note_id) REFERENCES credit_notes(id);

-- ------------------------------------------------------------------ deposits, refunds, payments, claims

ALTER TABLE deposits ADD COLUMN account_id UUID REFERENCES billing_accounts(id);
ALTER TABLE deposits ADD COLUMN idempotency_key VARCHAR(100);
ALTER TABLE deposits ADD COLUMN refunded_amount NUMERIC(14,2) NOT NULL DEFAULT 0;
ALTER TABLE deposits ADD COLUMN received_by UUID;
ALTER TABLE deposits ADD COLUMN reconciliation_status VARCHAR(20) NOT NULL DEFAULT 'NOT_REQUIRED';
CREATE UNIQUE INDEX uk_deposits_idempotency ON deposits (tenant_id, hospital_id, idempotency_key) WHERE idempotency_key IS NOT NULL;
ALTER TABLE deposits ADD CONSTRAINT ck_deposits_refunded CHECK (refunded_amount >= 0 AND balance + refunded_amount <= amount);
ALTER TABLE deposits ADD CONSTRAINT ck_deposits_reconciliation CHECK (reconciliation_status IN ('NOT_REQUIRED', 'PENDING', 'RECONCILED', 'DISPUTED'));
CREATE INDEX idx_deposits_account ON deposits (account_id);

ALTER TABLE refunds ALTER COLUMN invoice_id DROP NOT NULL;
ALTER TABLE refunds ALTER COLUMN payment_id DROP NOT NULL;
ALTER TABLE refunds ADD COLUMN deposit_id UUID REFERENCES deposits(id);
ALTER TABLE refunds ADD COLUMN account_id UUID REFERENCES billing_accounts(id);
ALTER TABLE refunds ADD COLUMN patient_id UUID;
ALTER TABLE refunds ADD COLUMN idempotency_key VARCHAR(100);
ALTER TABLE refunds ADD CONSTRAINT ck_refunds_source CHECK ((payment_id IS NOT NULL AND invoice_id IS NOT NULL AND deposit_id IS NULL)
    OR (deposit_id IS NOT NULL AND payment_id IS NULL));
CREATE UNIQUE INDEX uk_refunds_idempotency ON refunds (tenant_id, hospital_id, idempotency_key) WHERE idempotency_key IS NOT NULL;
CREATE INDEX idx_refunds_deposit ON refunds (deposit_id) WHERE deposit_id IS NOT NULL;

ALTER TABLE payments ADD COLUMN account_id UUID REFERENCES billing_accounts(id);
ALTER TABLE payments ADD COLUMN reconciliation_status VARCHAR(20) NOT NULL DEFAULT 'NOT_REQUIRED';
ALTER TABLE payments ADD COLUMN reconciled_by UUID;
ALTER TABLE payments ADD COLUMN reconciled_at TIMESTAMPTZ;
ALTER TABLE payments ADD COLUMN reconciliation_note VARCHAR(500);
UPDATE payments SET reconciliation_status = 'PENDING' WHERE payment_mode IN ('CARD', 'UPI', 'NET_BANKING', 'CHEQUE');
UPDATE deposits SET reconciliation_status = 'PENDING' WHERE payment_mode IN ('CARD', 'UPI', 'NET_BANKING', 'CHEQUE');
ALTER TABLE payments ADD CONSTRAINT ck_payments_reconciliation CHECK (reconciliation_status IN ('NOT_REQUIRED', 'PENDING', 'RECONCILED', 'DISPUTED'));

ALTER TABLE insurance_claims ADD COLUMN account_id UUID REFERENCES billing_accounts(id);
ALTER TABLE insurance_claims ADD COLUMN payer_type VARCHAR(30);

ALTER TABLE ledger_entries DROP CONSTRAINT ck_ledger_entries_entry_type;
ALTER TABLE ledger_entries ADD CONSTRAINT ck_ledger_entries_entry_type CHECK (entry_type IN ('CHARGE', 'CHARGE_REVERSAL',
    'INVOICE_ISSUED', 'INVOICE_CANCELLED', 'DISCOUNT', 'PAYMENT', 'PAYMENT_REVERSAL', 'REFUND', 'DEPOSIT_RECEIVED',
    'DEPOSIT_APPLIED', 'DEPOSIT_REFUNDED', 'PAYER_SETTLEMENT', 'PAYER_SHORTFALL'));

-- ------------------------------------------------------------------ stored financial documents

-- Finalized financial PDFs (tax invoice, receipt, deposit receipt, credit note, final bill) are stored once and
-- served byte-for-byte afterwards. Interim statements are never stored: they change with every new charge.
CREATE TABLE financial_documents (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    account_id UUID REFERENCES billing_accounts(id),
    patient_id UUID NOT NULL,
    document_type VARCHAR(30) NOT NULL,
    reference_id UUID NOT NULL,
    document_version INT NOT NULL DEFAULT 1,
    document_number VARCHAR(40),
    state_tag VARCHAR(60),
    sha256 VARCHAR(64) NOT NULL,
    byte_size INT NOT NULL,
    content BYTEA NOT NULL,
    generated_by UUID,
    generated_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT uk_financial_documents UNIQUE (document_type, reference_id, document_version),
    CONSTRAINT ck_financial_documents_type CHECK (document_type IN ('TAX_INVOICE', 'RECEIPT', 'DEPOSIT_RECEIPT', 'CREDIT_NOTE', 'FINAL_BILL', 'REFUND_VOUCHER'))
);
CREATE INDEX idx_financial_documents_account ON financial_documents (account_id);
CREATE TRIGGER trg_financial_documents_no_update BEFORE UPDATE OR DELETE ON financial_documents
    FOR EACH ROW EXECUTE FUNCTION ledger_entries_append_only();

-- ------------------------------------------------------------------ backfill existing data into accounts

-- Same visit keys as AccountService.visitKey(): admission, else encounter, else appointment, else walk-in per day.
WITH keyed AS (
    SELECT c.id, c.tenant_id, c.hospital_id, c.patient_id, c.patient_name, c.patient_uhid, c.encounter_id, c.admission_id,
           c.source_type, c.source_id, c.charged_at,
           CASE WHEN c.admission_id IS NOT NULL THEN 'ADMISSION:' || c.admission_id
                WHEN c.encounter_id IS NOT NULL THEN 'ENCOUNTER:' || c.encounter_id
                WHEN c.source_type = 'APPOINTMENT' THEN 'APPOINTMENT:' || c.source_id
                ELSE 'WALKIN:' || c.patient_id || ':' || to_char(c.charged_at AT TIME ZONE 'Asia/Kolkata', 'YYYY-MM-DD') END AS visit_key
    FROM charges c
), grouped AS (
    SELECT tenant_id, hospital_id, visit_key, (array_agg(patient_id ORDER BY charged_at))[1] AS patient_id,
           max(patient_name) AS patient_name, max(patient_uhid) AS patient_uhid,
           (array_agg(encounter_id) FILTER (WHERE encounter_id IS NOT NULL))[1] AS encounter_id,
           (array_agg(admission_id) FILTER (WHERE admission_id IS NOT NULL))[1] AS admission_id,
           (array_agg(source_id) FILTER (WHERE source_type = 'APPOINTMENT'))[1] AS appointment_id,
           min(charged_at) AS opened_at
    FROM keyed GROUP BY tenant_id, hospital_id, visit_key
)
INSERT INTO billing_accounts (id, tenant_id, hospital_id, account_number, account_type, visit_key, patient_id, patient_name,
                              patient_uhid, encounter_id, admission_id, appointment_id, status, opened_at, created_at, updated_at, version)
SELECT gen_random_uuid(), tenant_id, hospital_id, 'ACC-M-' || upper(substr(md5(visit_key), 1, 10)),
       CASE WHEN visit_key LIKE 'ADMISSION:%' THEN 'IPD' WHEN visit_key LIKE 'WALKIN:%' THEN 'WALK_IN' ELSE 'OPD' END,
       visit_key, patient_id, patient_name, patient_uhid, encounter_id, admission_id, appointment_id, 'OPEN', opened_at, NOW(), NOW(), 0
FROM grouped;

UPDATE charges c SET account_id = a.id
FROM billing_accounts a
WHERE a.tenant_id = c.tenant_id AND a.hospital_id = c.hospital_id
  AND a.visit_key = CASE WHEN c.admission_id IS NOT NULL THEN 'ADMISSION:' || c.admission_id
                         WHEN c.encounter_id IS NOT NULL THEN 'ENCOUNTER:' || c.encounter_id
                         WHEN c.source_type = 'APPOINTMENT' THEN 'APPOINTMENT:' || c.source_id
                         ELSE 'WALKIN:' || c.patient_id || ':' || to_char(c.charged_at AT TIME ZONE 'Asia/Kolkata', 'YYYY-MM-DD') END;

UPDATE invoices i SET account_id = x.account_id
FROM (SELECT DISTINCT ON (l.invoice_id) l.invoice_id, c.account_id
      FROM invoice_lines l JOIN charges c ON c.id = l.charge_id ORDER BY l.invoice_id, l.created_at) x
WHERE x.invoice_id = i.id AND i.account_id IS NULL;

UPDATE payments p SET account_id = i.account_id FROM invoices i WHERE i.id = p.invoice_id AND p.account_id IS NULL;
UPDATE refunds r SET account_id = i.account_id, patient_id = i.patient_id FROM invoices i WHERE i.id = r.invoice_id AND r.account_id IS NULL;
UPDATE insurance_claims c SET account_id = i.account_id FROM invoices i WHERE i.id = c.invoice_id AND c.account_id IS NULL;
UPDATE deposits d SET account_id = a.id FROM billing_accounts a
WHERE d.admission_id IS NOT NULL AND a.tenant_id = d.tenant_id AND a.hospital_id = d.hospital_id
  AND a.visit_key = 'ADMISSION:' || d.admission_id AND d.account_id IS NULL;
