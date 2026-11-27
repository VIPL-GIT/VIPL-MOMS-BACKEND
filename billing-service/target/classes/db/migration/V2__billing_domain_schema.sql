-- billing-service: domain schema (generated from the service domain spec; reviewed and versioned).

CREATE TABLE charges (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    idempotency_key VARCHAR(200) NOT NULL,
    patient_id UUID NOT NULL,
    patient_name VARCHAR(200) NOT NULL,
    patient_uhid VARCHAR(30),
    encounter_id UUID,
    admission_id UUID,
    source_service VARCHAR(60) NOT NULL,
    source_type VARCHAR(40) NOT NULL,
    source_id UUID NOT NULL,
    service_id UUID,
    service_code VARCHAR(40),
    description VARCHAR(300) NOT NULL,
    charge_category VARCHAR(40) NOT NULL,
    quantity NUMERIC(12,3) NOT NULL,
    unit_price NUMERIC(12,2) NOT NULL,
    tax_percent NUMERIC(5,2) NOT NULL,
    hsn_sac_code VARCHAR(12),
    discount_allowed BOOLEAN NOT NULL DEFAULT TRUE,
    gross_amount NUMERIC(14,2) NOT NULL,
    tax_amount NUMERIC(14,2) NOT NULL,
    net_amount NUMERIC(14,2) NOT NULL,
    department_id UUID,
    ordered_by_staff_id UUID,
    charged_at TIMESTAMPTZ NOT NULL,
    status VARCHAR(40) NOT NULL DEFAULT 'UNBILLED',
    reversal_of_id UUID,
    cancellation_reason VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_charges_unit_price_min CHECK (unit_price IS NULL OR unit_price >= 0),
    CONSTRAINT ck_charges_tax_percent_min CHECK (tax_percent IS NULL OR tax_percent >= 0),
    CONSTRAINT ck_charges_status CHECK (status IN ('UNBILLED', 'BILLED', 'CANCELLED')),
    CONSTRAINT uk_charges_idempotency UNIQUE (idempotency_key),
    CONSTRAINT ck_charges_quantity CHECK (quantity <> 0)
);
CREATE INDEX idx_charges_scope ON charges (tenant_id, hospital_id, status);
CREATE INDEX idx_charges_patient_unbilled ON charges (tenant_id, hospital_id, patient_id, status);
CREATE INDEX idx_charges_source ON charges (source_type, source_id);
CREATE INDEX idx_charges_admission ON charges (admission_id);
CREATE INDEX idx_charges_encounter ON charges (encounter_id);

CREATE TABLE invoices (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    invoice_number VARCHAR(30) NOT NULL,
    patient_id UUID NOT NULL,
    patient_name VARCHAR(200) NOT NULL,
    patient_uhid VARCHAR(30),
    encounter_id UUID,
    admission_id UUID,
    invoice_type VARCHAR(40) NOT NULL,
    payer_type VARCHAR(40) NOT NULL DEFAULT 'SELF',
    status VARCHAR(40) NOT NULL DEFAULT 'DRAFT',
    subtotal NUMERIC(14,2) NOT NULL,
    discount_amount NUMERIC(14,2) NOT NULL DEFAULT 0,
    discount_reason VARCHAR(500),
    discount_approved_by UUID,
    tax_amount NUMERIC(14,2) NOT NULL,
    total_amount NUMERIC(14,2) NOT NULL,
    paid_amount NUMERIC(14,2) NOT NULL DEFAULT 0,
    refunded_amount NUMERIC(14,2) NOT NULL DEFAULT 0,
    balance_due NUMERIC(14,2) NOT NULL,
    issued_at TIMESTAMPTZ,
    due_date DATE,
    cancelled_at TIMESTAMPTZ,
    cancellation_reason VARCHAR(500),
    notes VARCHAR(1000),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_invoices_invoice_type CHECK (invoice_type IN ('OPD', 'IPD', 'PHARMACY', 'EMERGENCY', 'MISC')),
    CONSTRAINT ck_invoices_payer_type CHECK (payer_type IN ('SELF', 'INSURANCE', 'CORPORATE', 'GOVERNMENT_SCHEME')),
    CONSTRAINT ck_invoices_status CHECK (status IN ('DRAFT', 'ISSUED', 'PARTIALLY_PAID', 'PAID', 'CANCELLED')),
    CONSTRAINT ck_invoices_discount_amount_min CHECK (discount_amount IS NULL OR discount_amount >= 0),
    CONSTRAINT ck_invoices_paid_amount_min CHECK (paid_amount IS NULL OR paid_amount >= 0),
    CONSTRAINT ck_invoices_refunded_amount_min CHECK (refunded_amount IS NULL OR refunded_amount >= 0),
    CONSTRAINT uk_invoices_invoice_number UNIQUE (tenant_id, hospital_id, invoice_number),
    CONSTRAINT ck_invoices_amounts CHECK (total_amount >= 0 AND paid_amount <= total_amount + refunded_amount)
);
CREATE INDEX idx_invoices_scope ON invoices (tenant_id, hospital_id, status);
CREATE INDEX idx_invoices_patient ON invoices (tenant_id, hospital_id, patient_id, status);
CREATE INDEX idx_invoices_admission ON invoices (admission_id);

CREATE TABLE invoice_lines (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    invoice_id UUID NOT NULL REFERENCES invoices(id),
    charge_id UUID NOT NULL REFERENCES charges(id),
    description VARCHAR(300) NOT NULL,
    charge_category VARCHAR(40) NOT NULL,
    hsn_sac_code VARCHAR(12),
    quantity NUMERIC(12,3) NOT NULL,
    unit_price NUMERIC(12,2) NOT NULL,
    tax_percent NUMERIC(5,2) NOT NULL,
    gross_amount NUMERIC(14,2) NOT NULL,
    tax_amount NUMERIC(14,2) NOT NULL,
    net_amount NUMERIC(14,2) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0
);
CREATE INDEX idx_invoice_lines_scope ON invoice_lines (tenant_id, hospital_id);
CREATE INDEX idx_invoice_lines_invoice_id ON invoice_lines (invoice_id);
CREATE INDEX idx_invoice_lines_charge_id ON invoice_lines (charge_id);

CREATE TABLE deposits (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    deposit_number VARCHAR(30) NOT NULL,
    patient_id UUID NOT NULL,
    patient_name VARCHAR(200) NOT NULL,
    admission_id UUID,
    amount NUMERIC(14,2) NOT NULL,
    balance NUMERIC(14,2) NOT NULL,
    payment_mode VARCHAR(40) NOT NULL,
    transaction_reference VARCHAR(100),
    received_at TIMESTAMPTZ NOT NULL,
    status VARCHAR(40) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_deposits_amount_min CHECK (amount IS NULL OR amount >= 0.01),
    CONSTRAINT ck_deposits_balance_min CHECK (balance IS NULL OR balance >= 0),
    CONSTRAINT ck_deposits_payment_mode CHECK (payment_mode IN ('CASH', 'CARD', 'UPI', 'NET_BANKING', 'CHEQUE', 'INSURANCE', 'DEPOSIT')),
    CONSTRAINT ck_deposits_status CHECK (status IN ('ACTIVE', 'EXHAUSTED', 'REFUNDED')),
    CONSTRAINT uk_deposits_deposit_number UNIQUE (tenant_id, hospital_id, deposit_number),
    CONSTRAINT ck_deposits_balance CHECK (balance <= amount)
);
CREATE INDEX idx_deposits_scope ON deposits (tenant_id, hospital_id, status);

CREATE TABLE payments (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    receipt_number VARCHAR(30) NOT NULL,
    invoice_id UUID NOT NULL REFERENCES invoices(id),
    patient_id UUID NOT NULL,
    amount NUMERIC(14,2) NOT NULL,
    payment_mode VARCHAR(40) NOT NULL,
    transaction_reference VARCHAR(100),
    deposit_id UUID REFERENCES deposits(id),
    received_at TIMESTAMPTZ NOT NULL,
    received_by UUID NOT NULL,
    status VARCHAR(40) NOT NULL DEFAULT 'COMPLETED',
    idempotency_key VARCHAR(100) NOT NULL,
    reversal_reason VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_payments_amount_min CHECK (amount IS NULL OR amount >= 0.01),
    CONSTRAINT ck_payments_payment_mode CHECK (payment_mode IN ('CASH', 'CARD', 'UPI', 'NET_BANKING', 'CHEQUE', 'INSURANCE', 'DEPOSIT')),
    CONSTRAINT ck_payments_status CHECK (status IN ('COMPLETED', 'REVERSED')),
    CONSTRAINT uk_payments_receipt_number UNIQUE (tenant_id, hospital_id, receipt_number),
    CONSTRAINT uk_payments_idempotency UNIQUE (tenant_id, hospital_id, idempotency_key)
);
CREATE INDEX idx_payments_scope ON payments (tenant_id, hospital_id, status);
CREATE INDEX idx_payments_invoice_id ON payments (invoice_id);
CREATE INDEX idx_payments_deposit_id ON payments (deposit_id);

CREATE TABLE refunds (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    refund_number VARCHAR(30) NOT NULL,
    invoice_id UUID NOT NULL REFERENCES invoices(id),
    payment_id UUID NOT NULL REFERENCES payments(id),
    amount NUMERIC(14,2) NOT NULL,
    reason VARCHAR(500) NOT NULL,
    refund_mode VARCHAR(40) NOT NULL,
    status VARCHAR(40) NOT NULL DEFAULT 'REQUESTED',
    requested_by UUID NOT NULL,
    approved_by UUID,
    approved_at TIMESTAMPTZ,
    paid_at TIMESTAMPTZ,
    transaction_reference VARCHAR(100),
    rejection_reason VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_refunds_amount_min CHECK (amount IS NULL OR amount >= 0.01),
    CONSTRAINT ck_refunds_refund_mode CHECK (refund_mode IN ('CASH', 'CARD', 'UPI', 'NET_BANKING', 'CHEQUE', 'INSURANCE', 'DEPOSIT')),
    CONSTRAINT ck_refunds_status CHECK (status IN ('REQUESTED', 'APPROVED', 'PAID', 'REJECTED')),
    CONSTRAINT uk_refunds_refund_number UNIQUE (tenant_id, hospital_id, refund_number)
);
CREATE INDEX idx_refunds_scope ON refunds (tenant_id, hospital_id, status);
CREATE INDEX idx_refunds_invoice_id ON refunds (invoice_id);
CREATE INDEX idx_refunds_payment_id ON refunds (payment_id);

CREATE TABLE insurance_claims (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    claim_number VARCHAR(30) NOT NULL,
    invoice_id UUID NOT NULL REFERENCES invoices(id),
    patient_id UUID NOT NULL,
    insurer_name VARCHAR(200) NOT NULL,
    tpa_name VARCHAR(200),
    policy_number VARCHAR(100) NOT NULL,
    pre_authorization_number VARCHAR(100),
    claimed_amount NUMERIC(14,2) NOT NULL,
    approved_amount NUMERIC(14,2),
    settled_amount NUMERIC(14,2),
    status VARCHAR(40) NOT NULL DEFAULT 'DRAFT',
    submitted_at TIMESTAMPTZ,
    settled_at TIMESTAMPTZ,
    remarks VARCHAR(1000),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_insurance_claims_claimed_amount_min CHECK (claimed_amount IS NULL OR claimed_amount >= 0.01),
    CONSTRAINT ck_insurance_claims_approved_amount_min CHECK (approved_amount IS NULL OR approved_amount >= 0),
    CONSTRAINT ck_insurance_claims_settled_amount_min CHECK (settled_amount IS NULL OR settled_amount >= 0),
    CONSTRAINT ck_insurance_claims_status CHECK (status IN ('DRAFT', 'SUBMITTED', 'QUERY_RAISED', 'APPROVED', 'PARTIALLY_APPROVED', 'REJECTED', 'SETTLED')),
    CONSTRAINT uk_insurance_claims_claim_number UNIQUE (tenant_id, hospital_id, claim_number),
    CONSTRAINT ck_claims_approved CHECK (approved_amount IS NULL OR approved_amount <= claimed_amount)
);
CREATE INDEX idx_insurance_claims_scope ON insurance_claims (tenant_id, hospital_id, status);
CREATE INDEX idx_insurance_claims_invoice_id ON insurance_claims (invoice_id);

CREATE TABLE ledger_entries (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    entry_type VARCHAR(40) NOT NULL,
    patient_id UUID NOT NULL,
    invoice_id UUID,
    reference_type VARCHAR(40) NOT NULL,
    reference_id UUID NOT NULL,
    debit NUMERIC(14,2) NOT NULL,
    credit NUMERIC(14,2) NOT NULL,
    narration VARCHAR(300),
    occurred_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_ledger_entries_entry_type CHECK (entry_type IN ('CHARGE', 'CHARGE_REVERSAL', 'INVOICE_ISSUED', 'INVOICE_CANCELLED', 'DISCOUNT', 'PAYMENT', 'PAYMENT_REVERSAL', 'REFUND', 'DEPOSIT_RECEIVED', 'DEPOSIT_APPLIED', 'DEPOSIT_REFUNDED')),
    CONSTRAINT ck_ledger_entries_debit_min CHECK (debit IS NULL OR debit >= 0),
    CONSTRAINT ck_ledger_entries_credit_min CHECK (credit IS NULL OR credit >= 0)
);
CREATE INDEX idx_ledger_entries_scope ON ledger_entries (tenant_id, hospital_id);
CREATE INDEX idx_ledger_patient ON ledger_entries (tenant_id, hospital_id, patient_id, occurred_at);
