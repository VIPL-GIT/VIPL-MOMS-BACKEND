-- inventory-service: domain schema (generated from the service domain spec; reviewed and versioned).

CREATE TABLE suppliers (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    code VARCHAR(30) NOT NULL,
    name VARCHAR(200) NOT NULL,
    gstin VARCHAR(15),
    drug_license_number VARCHAR(60),
    contact_person VARCHAR(150),
    mobile VARCHAR(10),
    email VARCHAR(200),
    address VARCHAR(500),
    payment_terms_days INTEGER,
    status VARCHAR(40) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_suppliers_payment_terms_days_min CHECK (payment_terms_days IS NULL OR payment_terms_days >= 0),
    CONSTRAINT ck_suppliers_status CHECK (status IN ('ACTIVE', 'INACTIVE', 'BLACKLISTED'))
);
CREATE INDEX idx_suppliers_scope ON suppliers (tenant_id, hospital_id, status);
CREATE UNIQUE INDEX uk_suppliers_code ON suppliers (tenant_id, hospital_id, lower(code));

CREATE TABLE inventory_stores (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    code VARCHAR(30) NOT NULL,
    name VARCHAR(150) NOT NULL,
    department_id UUID,
    central_store BOOLEAN NOT NULL DEFAULT FALSE,
    status VARCHAR(40) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_inventory_stores_status CHECK (status IN ('ACTIVE', 'INACTIVE', 'BLACKLISTED'))
);
CREATE INDEX idx_inventory_stores_scope ON inventory_stores (tenant_id, hospital_id, status);
CREATE UNIQUE INDEX uk_inventory_stores_code ON inventory_stores (tenant_id, hospital_id, lower(code));

CREATE TABLE inventory_items (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    code VARCHAR(40) NOT NULL,
    name VARCHAR(200) NOT NULL,
    category VARCHAR(40) NOT NULL,
    unit_of_measure VARCHAR(20) NOT NULL,
    batch_tracked BOOLEAN NOT NULL DEFAULT TRUE,
    reorder_level INTEGER NOT NULL DEFAULT 0,
    reorder_quantity INTEGER,
    last_purchase_price NUMERIC(12,2),
    gst_percent NUMERIC(5,2) NOT NULL DEFAULT 18,
    hsn_code VARCHAR(8),
    status VARCHAR(40) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_inventory_items_category CHECK (category IN ('CONSUMABLE', 'SURGICAL', 'LINEN', 'STATIONERY', 'HOUSEKEEPING', 'REAGENT', 'IMPLANT', 'EQUIPMENT_SPARE', 'OTHER')),
    CONSTRAINT ck_inventory_items_reorder_level_min CHECK (reorder_level IS NULL OR reorder_level >= 0),
    CONSTRAINT ck_inventory_items_reorder_quantity_min CHECK (reorder_quantity IS NULL OR reorder_quantity >= 0),
    CONSTRAINT ck_inventory_items_last_purchase_price_min CHECK (last_purchase_price IS NULL OR last_purchase_price >= 0),
    CONSTRAINT ck_inventory_items_gst_percent_min CHECK (gst_percent IS NULL OR gst_percent >= 0),
    CONSTRAINT ck_inventory_items_status CHECK (status IN ('ACTIVE', 'INACTIVE', 'BLACKLISTED'))
);
CREATE INDEX idx_inventory_items_scope ON inventory_items (tenant_id, hospital_id, status);
CREATE UNIQUE INDEX uk_inventory_items_code ON inventory_items (tenant_id, hospital_id, lower(code));

CREATE TABLE purchase_requisitions (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    requisition_number VARCHAR(30) NOT NULL,
    store_id UUID NOT NULL REFERENCES inventory_stores(id),
    requested_by UUID NOT NULL,
    justification VARCHAR(1000) NOT NULL,
    status VARCHAR(40) NOT NULL DEFAULT 'SUBMITTED',
    approved_by UUID,
    decided_at TIMESTAMPTZ,
    decision_remarks VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_purchase_requisitions_status CHECK (status IN ('DRAFT', 'SUBMITTED', 'APPROVED', 'REJECTED', 'ORDERED', 'CANCELLED')),
    CONSTRAINT uk_purchase_requisitions_requisition_number UNIQUE (tenant_id, hospital_id, requisition_number)
);
CREATE INDEX idx_purchase_requisitions_scope ON purchase_requisitions (tenant_id, hospital_id, status);
CREATE INDEX idx_purchase_requisitions_store_id ON purchase_requisitions (store_id);

CREATE TABLE purchase_requisition_lines (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    requisition_id UUID NOT NULL REFERENCES purchase_requisitions(id),
    item_id UUID NOT NULL REFERENCES inventory_items(id),
    quantity INTEGER NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_purchase_requisition_lines_quantity_min CHECK (quantity IS NULL OR quantity >= 1)
);
CREATE INDEX idx_purchase_requisition_lines_scope ON purchase_requisition_lines (tenant_id, hospital_id);
CREATE INDEX idx_purchase_requisition_lines_requisition_id ON purchase_requisition_lines (requisition_id);
CREATE INDEX idx_purchase_requisition_lines_item_id ON purchase_requisition_lines (item_id);

CREATE TABLE purchase_orders (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    po_number VARCHAR(30) NOT NULL,
    supplier_id UUID NOT NULL REFERENCES suppliers(id),
    store_id UUID NOT NULL REFERENCES inventory_stores(id),
    requisition_id UUID REFERENCES purchase_requisitions(id),
    expected_delivery_date DATE,
    status VARCHAR(40) NOT NULL DEFAULT 'DRAFT',
    subtotal NUMERIC(14,2) NOT NULL,
    tax_amount NUMERIC(14,2) NOT NULL,
    total_amount NUMERIC(14,2) NOT NULL,
    created_by_staff UUID NOT NULL,
    approved_by UUID,
    approved_at TIMESTAMPTZ,
    sent_at TIMESTAMPTZ,
    cancellation_reason VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_purchase_orders_status CHECK (status IN ('DRAFT', 'APPROVED', 'SENT', 'PARTIALLY_RECEIVED', 'RECEIVED', 'CLOSED', 'CANCELLED')),
    CONSTRAINT uk_purchase_orders_po_number UNIQUE (tenant_id, hospital_id, po_number)
);
CREATE INDEX idx_purchase_orders_scope ON purchase_orders (tenant_id, hospital_id, status);
CREATE INDEX idx_purchase_orders_supplier_id ON purchase_orders (supplier_id);
CREATE INDEX idx_purchase_orders_store_id ON purchase_orders (store_id);
CREATE INDEX idx_purchase_orders_requisition_id ON purchase_orders (requisition_id);

CREATE TABLE purchase_order_lines (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    purchase_order_id UUID NOT NULL REFERENCES purchase_orders(id),
    item_id UUID NOT NULL REFERENCES inventory_items(id),
    quantity_ordered INTEGER NOT NULL,
    quantity_received INTEGER NOT NULL DEFAULT 0,
    unit_price NUMERIC(12,2) NOT NULL,
    gst_percent NUMERIC(5,2) NOT NULL,
    line_total NUMERIC(14,2) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_purchase_order_lines_quantity_ordered_min CHECK (quantity_ordered IS NULL OR quantity_ordered >= 1),
    CONSTRAINT ck_purchase_order_lines_quantity_received_min CHECK (quantity_received IS NULL OR quantity_received >= 0),
    CONSTRAINT ck_purchase_order_lines_unit_price_min CHECK (unit_price IS NULL OR unit_price >= 0),
    CONSTRAINT ck_purchase_order_lines_gst_percent_min CHECK (gst_percent IS NULL OR gst_percent >= 0),
    CONSTRAINT ck_po_line_received CHECK (quantity_received <= quantity_ordered)
);
CREATE INDEX idx_purchase_order_lines_scope ON purchase_order_lines (tenant_id, hospital_id);
CREATE INDEX idx_purchase_order_lines_purchase_order_id ON purchase_order_lines (purchase_order_id);
CREATE INDEX idx_purchase_order_lines_item_id ON purchase_order_lines (item_id);

CREATE TABLE goods_receipts (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    grn_number VARCHAR(30) NOT NULL,
    purchase_order_id UUID NOT NULL REFERENCES purchase_orders(id),
    supplier_invoice_number VARCHAR(60) NOT NULL,
    supplier_invoice_date DATE NOT NULL,
    received_at TIMESTAMPTZ NOT NULL,
    received_by UUID NOT NULL,
    remarks VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT uk_goods_receipts_grn_number UNIQUE (tenant_id, hospital_id, grn_number),
    CONSTRAINT uk_grn_supplier_invoice UNIQUE (purchase_order_id, supplier_invoice_number)
);
CREATE INDEX idx_goods_receipts_scope ON goods_receipts (tenant_id, hospital_id);
CREATE INDEX idx_goods_receipts_purchase_order_id ON goods_receipts (purchase_order_id);

CREATE TABLE stock_balances (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    store_id UUID NOT NULL REFERENCES inventory_stores(id),
    item_id UUID NOT NULL REFERENCES inventory_items(id),
    batch_number VARCHAR(60) NOT NULL,
    expiry_date DATE,
    quantity INTEGER NOT NULL,
    unit_cost NUMERIC(12,2) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_stock_balances_quantity_min CHECK (quantity IS NULL OR quantity >= 0),
    CONSTRAINT uk_stock_balance UNIQUE (store_id, item_id, batch_number)
);
CREATE INDEX idx_stock_balances_scope ON stock_balances (tenant_id, hospital_id);
CREATE INDEX idx_stock_balances_store_id ON stock_balances (store_id);
CREATE INDEX idx_stock_balances_item_id ON stock_balances (item_id);

CREATE TABLE stock_movements (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    balance_id UUID NOT NULL REFERENCES stock_balances(id),
    movement_type VARCHAR(40) NOT NULL,
    quantity INTEGER NOT NULL,
    balance_after INTEGER NOT NULL,
    reference_type VARCHAR(40),
    reference_id UUID,
    issued_to_department_id UUID,
    reason VARCHAR(500),
    performed_by UUID,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_stock_movements_movement_type CHECK (movement_type IN ('RECEIPT', 'ISSUE', 'ADJUSTMENT_IN', 'ADJUSTMENT_OUT', 'RETURN', 'EXPIRY_WRITE_OFF')),
    CONSTRAINT ck_stock_movements_balance_after_min CHECK (balance_after IS NULL OR balance_after >= 0),
    CONSTRAINT ck_stock_movement_nonzero CHECK (quantity <> 0)
);
CREATE INDEX idx_stock_movements_scope ON stock_movements (tenant_id, hospital_id);
CREATE INDEX idx_stock_movements_balance_id ON stock_movements (balance_id);

CREATE TABLE assets (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    asset_tag VARCHAR(40) NOT NULL,
    name VARCHAR(200) NOT NULL,
    category VARCHAR(80) NOT NULL,
    manufacturer VARCHAR(150),
    model VARCHAR(100),
    serial_number VARCHAR(100),
    department_id UUID,
    location VARCHAR(200),
    purchase_date DATE,
    purchase_cost NUMERIC(14,2),
    warranty_until DATE,
    amc_vendor VARCHAR(150),
    amc_until DATE,
    next_maintenance_date DATE,
    calibration_due_date DATE,
    status VARCHAR(40) NOT NULL DEFAULT 'IN_SERVICE',
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_assets_purchase_cost_min CHECK (purchase_cost IS NULL OR purchase_cost >= 0),
    CONSTRAINT ck_assets_status CHECK (status IN ('IN_SERVICE', 'UNDER_MAINTENANCE', 'OUT_OF_ORDER', 'CONDEMNED'))
);
CREATE INDEX idx_assets_scope ON assets (tenant_id, hospital_id, status);
CREATE UNIQUE INDEX uk_assets_asset_tag ON assets (tenant_id, hospital_id, lower(asset_tag));

CREATE TABLE maintenance_records (
    id UUID PRIMARY KEY,
    tenant_id UUID NOT NULL,
    hospital_id UUID NOT NULL,
    asset_id UUID NOT NULL REFERENCES assets(id),
    maintenance_type VARCHAR(40) NOT NULL,
    performed_on DATE NOT NULL,
    performed_by VARCHAR(150) NOT NULL,
    findings VARCHAR(2000),
    cost NUMERIC(12,2),
    next_due_date DATE,
    created_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL,
    created_by UUID,
    updated_by UUID,
    version BIGINT NOT NULL DEFAULT 0,
    CONSTRAINT ck_maintenance_records_maintenance_type CHECK (maintenance_type IN ('PREVENTIVE', 'BREAKDOWN', 'CALIBRATION', 'AMC_VISIT', 'INSTALLATION')),
    CONSTRAINT ck_maintenance_records_cost_min CHECK (cost IS NULL OR cost >= 0)
);
CREATE INDEX idx_maintenance_records_scope ON maintenance_records (tenant_id, hospital_id);
CREATE INDEX idx_maintenance_records_asset_id ON maintenance_records (asset_id);
