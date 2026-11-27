-- pharmacy-service: domain schema (generated from the service domain spec; reviewed and versioned).

CREATE TABLE pharmacy_stores (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    code VARCHAR(30) NOT NULL,
    name VARCHAR(150) NOT NULL,
    store_type VARCHAR(40) NOT NULL,
    location VARCHAR(200),
    drug_license_number VARCHAR(60),
    status VARCHAR(40) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_pharmacy_stores_store_type CHECK (store_type IN ('OPD', 'IPD', 'EMERGENCY', 'OT', 'CENTRAL')),
    CONSTRAINT ck_pharmacy_stores_status CHECK (status IN ('ACTIVE', 'INACTIVE'))
);
CREATE INDEX idx_pharmacy_stores_scope ON pharmacy_stores (tenant_id, hospital_id, status);
CREATE UNIQUE INDEX uk_pharmacy_stores_code ON pharmacy_stores (tenant_id, hospital_id, lower(code));

CREATE TABLE stock_policies (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    store_id UUID NOT NULL REFERENCES pharmacy_stores(id),
    medicine_id UUID NOT NULL,
    medicine_name VARCHAR(200) NOT NULL,
    reorder_level INTEGER NOT NULL,
    maximum_level INTEGER,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_stock_policies_reorder_level_min CHECK (reorder_level IS NULL OR reorder_level >= 0),
    CONSTRAINT ck_stock_policies_maximum_level_min CHECK (maximum_level IS NULL OR maximum_level >= 0),
    CONSTRAINT uk_stock_policy UNIQUE (store_id, medicine_id),
    CONSTRAINT ck_stock_policy_levels CHECK (maximum_level IS NULL OR maximum_level >= reorder_level)
);
CREATE INDEX idx_stock_policies_scope ON stock_policies (tenant_id, hospital_id);
CREATE INDEX idx_stock_policies_store_id ON stock_policies (store_id);

CREATE TABLE medicine_batches (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    store_id UUID NOT NULL REFERENCES pharmacy_stores(id),
    medicine_id UUID NOT NULL,
    medicine_name VARCHAR(200) NOT NULL,
    batch_number VARCHAR(60) NOT NULL,
    expiry_date DATE NOT NULL,
    quantity_on_hand INTEGER NOT NULL,
    unit_cost NUMERIC(12,4) NOT NULL,
    mrp NUMERIC(12,2) NOT NULL,
    selling_price NUMERIC(12,2) NOT NULL,
    gst_percent NUMERIC(5,2) NOT NULL,
    supplier_name VARCHAR(200),
    received_at TIMESTAMPTZ NOT NULL,
    status VARCHAR(40) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_medicine_batches_quantity_on_hand_min CHECK (quantity_on_hand IS NULL OR quantity_on_hand >= 0),
    CONSTRAINT ck_medicine_batches_unit_cost_min CHECK (unit_cost IS NULL OR unit_cost >= 0),
    CONSTRAINT ck_medicine_batches_mrp_min CHECK (mrp IS NULL OR mrp >= 0),
    CONSTRAINT ck_medicine_batches_selling_price_min CHECK (selling_price IS NULL OR selling_price >= 0),
    CONSTRAINT ck_medicine_batches_gst_percent_min CHECK (gst_percent IS NULL OR gst_percent >= 0),
    CONSTRAINT ck_medicine_batches_status CHECK (status IN ('ACTIVE', 'QUARANTINED', 'EXPIRED', 'EXHAUSTED')),
    CONSTRAINT uk_medicine_batch UNIQUE (store_id, medicine_id, batch_number),
    CONSTRAINT ck_batch_price CHECK (selling_price <= mrp)
);
CREATE INDEX idx_medicine_batches_scope ON medicine_batches (tenant_id, hospital_id, status);
CREATE INDEX idx_medicine_batches_store_id ON medicine_batches (store_id);
CREATE INDEX idx_batches_fefo ON medicine_batches (store_id, medicine_id, status, expiry_date);

CREATE TABLE stock_transactions (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    batch_id UUID NOT NULL REFERENCES medicine_batches(id),
    transaction_type VARCHAR(40) NOT NULL,
    quantity INTEGER NOT NULL,
    balance_after INTEGER NOT NULL,
    reference_type VARCHAR(40),
    reference_id UUID,
    reason VARCHAR(500),
    performed_by UUID,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_stock_transactions_transaction_type CHECK (transaction_type IN ('RECEIPT', 'DISPENSE', 'RETURN', 'ADJUSTMENT_IN', 'ADJUSTMENT_OUT', 'EXPIRY_WRITE_OFF')),
    CONSTRAINT ck_stock_transactions_balance_after_min CHECK (balance_after IS NULL OR balance_after >= 0),
    CONSTRAINT ck_stock_txn_nonzero CHECK (quantity <> 0)
);
CREATE INDEX idx_stock_transactions_scope ON stock_transactions (tenant_id, hospital_id);
CREATE INDEX idx_stock_transactions_batch_id ON stock_transactions (batch_id);
CREATE INDEX idx_stock_txn_batch ON stock_transactions (batch_id, created_at);

CREATE TABLE pharmacy_prescriptions (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    prescription_id UUID NOT NULL,
    prescription_number VARCHAR(30) NOT NULL,
    encounter_id UUID NOT NULL,
    admission_id UUID,
    patient_id UUID NOT NULL,
    patient_name VARCHAR(200) NOT NULL,
    patient_uhid VARCHAR(30),
    prescriber_id UUID NOT NULL,
    prescriber_name VARCHAR(200) NOT NULL,
    issued_at TIMESTAMPTZ NOT NULL,
    status VARCHAR(40) NOT NULL DEFAULT 'PENDING',
    cancellation_reason VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_pharmacy_prescriptions_status CHECK (status IN ('PENDING', 'PARTIALLY_DISPENSED', 'DISPENSED', 'CANCELLED')),
    CONSTRAINT uk_pharmacy_prescriptions_source UNIQUE (prescription_id)
);
CREATE INDEX idx_pharmacy_prescriptions_scope ON pharmacy_prescriptions (tenant_id, hospital_id, status);
CREATE INDEX idx_pharmacy_rx_queue ON pharmacy_prescriptions (tenant_id, hospital_id, status, issued_at);

CREATE TABLE pharmacy_prescription_items (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    prescription_id UUID NOT NULL REFERENCES pharmacy_prescriptions(id),
    prescription_item_id UUID NOT NULL,
    medicine_id UUID NOT NULL,
    medicine_name VARCHAR(200) NOT NULL,
    dose VARCHAR(60),
    route VARCHAR(30),
    frequency VARCHAR(60),
    duration_days INTEGER,
    instructions VARCHAR(500),
    quantity_prescribed INTEGER NOT NULL,
    quantity_dispensed INTEGER NOT NULL DEFAULT 0,
    quantity_returned INTEGER NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_pharmacy_prescription_items_quantity_prescribed_min CHECK (quantity_prescribed IS NULL OR quantity_prescribed >= 1),
    CONSTRAINT ck_pharmacy_prescription_items_quantity_dispensed_min CHECK (quantity_dispensed IS NULL OR quantity_dispensed >= 0),
    CONSTRAINT ck_pharmacy_prescription_items_quantity_returned_min CHECK (quantity_returned IS NULL OR quantity_returned >= 0),
    CONSTRAINT ck_rx_item_dispense CHECK (quantity_dispensed <= quantity_prescribed AND quantity_returned <= quantity_dispensed)
);
CREATE INDEX idx_pharmacy_prescription_items_scope ON pharmacy_prescription_items (tenant_id, hospital_id);
CREATE INDEX idx_pharmacy_prescription_items_prescription_id ON pharmacy_prescription_items (prescription_id);

CREATE TABLE dispensations (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    dispensation_number VARCHAR(30) NOT NULL,
    prescription_id UUID NOT NULL REFERENCES pharmacy_prescriptions(id),
    store_id UUID NOT NULL REFERENCES pharmacy_stores(id),
    patient_id UUID NOT NULL,
    dispensed_at TIMESTAMPTZ NOT NULL,
    dispensed_by UUID NOT NULL,
    total_amount NUMERIC(14,2) NOT NULL,
    status VARCHAR(40) NOT NULL DEFAULT 'COMPLETED',
    counselling_notes VARCHAR(1000),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_dispensations_status CHECK (status IN ('COMPLETED', 'PARTIALLY_RETURNED', 'RETURNED')),
    CONSTRAINT uk_dispensations_dispensation_number UNIQUE (tenant_id, hospital_id, dispensation_number)
);
CREATE INDEX idx_dispensations_scope ON dispensations (tenant_id, hospital_id, status);
CREATE INDEX idx_dispensations_prescription_id ON dispensations (prescription_id);
CREATE INDEX idx_dispensations_store_id ON dispensations (store_id);

CREATE TABLE dispensation_lines (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    dispensation_id UUID NOT NULL REFERENCES dispensations(id),
    prescription_item_id UUID NOT NULL REFERENCES pharmacy_prescription_items(id),
    batch_id UUID NOT NULL REFERENCES medicine_batches(id),
    medicine_name VARCHAR(200) NOT NULL,
    batch_number VARCHAR(60) NOT NULL,
    expiry_date DATE NOT NULL,
    quantity INTEGER NOT NULL,
    returned_quantity INTEGER NOT NULL DEFAULT 0,
    unit_price NUMERIC(12,2) NOT NULL,
    gst_percent NUMERIC(5,2) NOT NULL,
    line_amount NUMERIC(14,2) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_dispensation_lines_quantity_min CHECK (quantity IS NULL OR quantity >= 1),
    CONSTRAINT ck_dispensation_lines_returned_quantity_min CHECK (returned_quantity IS NULL OR returned_quantity >= 0),
    CONSTRAINT ck_dispensation_line_return CHECK (returned_quantity <= quantity)
);
CREATE INDEX idx_dispensation_lines_scope ON dispensation_lines (tenant_id, hospital_id);
CREATE INDEX idx_dispensation_lines_dispensation_id ON dispensation_lines (dispensation_id);
CREATE INDEX idx_dispensation_lines_prescription_item_id ON dispensation_lines (prescription_item_id);
CREATE INDEX idx_dispensation_lines_batch_id ON dispensation_lines (batch_id);
