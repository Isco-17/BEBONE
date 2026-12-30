CREATE TABLE suppliers (
    id BIGSERIAL PRIMARY KEY,
    supplier_code VARCHAR(40) NOT NULL,
    business_name VARCHAR(180) NOT NULL,
    contact_person VARCHAR(120),
    phone VARCHAR(40),
    email VARCHAR(160),
    address VARCHAR(500),
    notes VARCHAR(1000),
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'INACTIVE')),
    created_by BIGINT REFERENCES users(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_suppliers_code UNIQUE (supplier_code)
);
CREATE UNIQUE INDEX uk_suppliers_code_lower ON suppliers (LOWER(supplier_code));
CREATE INDEX idx_suppliers_status ON suppliers (status);
CREATE INDEX idx_suppliers_name ON suppliers (LOWER(business_name));

CREATE TABLE purchase_requisitions (
    id BIGSERIAL PRIMARY KEY,
    requisition_number VARCHAR(80) NOT NULL,
    requested_by BIGINT NOT NULL REFERENCES users(id),
    department VARCHAR(120),
    required_by DATE,
    justification VARCHAR(1000),
    status VARCHAR(30) NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT','SUBMITTED','RETURNED','APPROVED','REJECTED','CONVERTED','CANCELLED')),
    submitted_at TIMESTAMPTZ,
    approved_by BIGINT REFERENCES users(id),
    approved_at TIMESTAMPTZ,
    decision_comment VARCHAR(1000),
    converted_po_id BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_purchase_requisitions_number UNIQUE (requisition_number)
);
CREATE INDEX idx_purchase_requisitions_status ON purchase_requisitions (status, created_at DESC);
CREATE INDEX idx_purchase_requisitions_requested_by ON purchase_requisitions (requested_by);

CREATE TABLE purchase_requisition_lines (
    id BIGSERIAL PRIMARY KEY,
    requisition_id BIGINT NOT NULL REFERENCES purchase_requisitions(id) ON DELETE CASCADE,
    product_id BIGINT NOT NULL REFERENCES products(id),
    requested_quantity NUMERIC(18,4) NOT NULL CHECK (requested_quantity > 0),
    base_uom_id BIGINT NOT NULL REFERENCES units_of_measure(id),
    notes VARCHAR(500)
);
CREATE INDEX idx_purchase_requisition_lines_req ON purchase_requisition_lines (requisition_id);

CREATE TABLE purchase_orders (
    id BIGSERIAL PRIMARY KEY,
    po_number VARCHAR(80) NOT NULL,
    supplier_id BIGINT NOT NULL REFERENCES suppliers(id),
    requisition_id BIGINT REFERENCES purchase_requisitions(id),
    order_date DATE NOT NULL,
    expected_delivery_date DATE,
    currency_code VARCHAR(10) NOT NULL,
    status VARCHAR(30) NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT','PENDING_APPROVAL','APPROVED','ISSUED','PARTIALLY_RECEIVED','FULLY_RECEIVED','CLOSED','CANCELLED')),
    subtotal NUMERIC(19,4) NOT NULL DEFAULT 0 CHECK (subtotal >= 0),
    tax_amount NUMERIC(19,4) NOT NULL DEFAULT 0 CHECK (tax_amount >= 0),
    total_amount NUMERIC(19,4) NOT NULL DEFAULT 0 CHECK (total_amount >= 0),
    notes VARCHAR(1000),
    source_reference VARCHAR(120),
    created_by BIGINT NOT NULL REFERENCES users(id),
    approved_by BIGINT REFERENCES users(id),
    approved_at TIMESTAMPTZ,
    issued_by BIGINT REFERENCES users(id),
    issued_at TIMESTAMPTZ,
    cancelled_by BIGINT REFERENCES users(id),
    cancelled_at TIMESTAMPTZ,
    cancel_reason VARCHAR(1000),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_purchase_orders_number UNIQUE (po_number)
);
CREATE INDEX idx_purchase_orders_status ON purchase_orders (status, order_date DESC);
CREATE INDEX idx_purchase_orders_supplier ON purchase_orders (supplier_id, order_date DESC);
CREATE INDEX idx_purchase_orders_requisition ON purchase_orders (requisition_id);
CREATE UNIQUE INDEX uk_purchase_orders_requisition_once ON purchase_orders (requisition_id) WHERE requisition_id IS NOT NULL;

ALTER TABLE purchase_requisitions
    ADD CONSTRAINT fk_purchase_requisitions_po FOREIGN KEY (converted_po_id) REFERENCES purchase_orders(id);

CREATE TABLE purchase_order_lines (
    id BIGSERIAL PRIMARY KEY,
    purchase_order_id BIGINT NOT NULL REFERENCES purchase_orders(id) ON DELETE CASCADE,
    product_id BIGINT NOT NULL REFERENCES products(id),
    ordered_quantity NUMERIC(18,4) NOT NULL CHECK (ordered_quantity > 0),
    received_quantity NUMERIC(18,4) NOT NULL DEFAULT 0 CHECK (received_quantity >= 0),
    unit_price NUMERIC(19,4) NOT NULL CHECK (unit_price >= 0),
    base_uom_id BIGINT NOT NULL REFERENCES units_of_measure(id),
    line_total NUMERIC(19,4) NOT NULL CHECK (line_total >= 0),
    notes VARCHAR(500),
    CONSTRAINT uk_po_lines_order_product UNIQUE (purchase_order_id, product_id)
);
CREATE INDEX idx_purchase_order_lines_po ON purchase_order_lines (purchase_order_id);

CREATE TABLE goods_receipts (
    id BIGSERIAL PRIMARY KEY,
    grn_number VARCHAR(80) NOT NULL,
    purchase_order_id BIGINT NOT NULL REFERENCES purchase_orders(id),
    warehouse_id BIGINT NOT NULL REFERENCES warehouses(id),
    supplier_delivery_reference VARCHAR(120),
    received_by BIGINT NOT NULL REFERENCES users(id),
    received_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    status VARCHAR(30) NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT','SUBMITTED','POSTED','REJECTED','REVERSED')),
    notes VARCHAR(1000),
    submitted_at TIMESTAMPTZ,
    posted_by BIGINT REFERENCES users(id),
    posted_at TIMESTAMPTZ,
    rejection_reason VARCHAR(1000),
    reversal_reason VARCHAR(1000),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_goods_receipts_number UNIQUE (grn_number)
);
CREATE INDEX idx_goods_receipts_po ON goods_receipts (purchase_order_id, received_at DESC);
CREATE INDEX idx_goods_receipts_warehouse ON goods_receipts (warehouse_id, received_at DESC);
CREATE INDEX idx_goods_receipts_status ON goods_receipts (status);

CREATE TABLE goods_receipt_lines (
    id BIGSERIAL PRIMARY KEY,
    goods_receipt_id BIGINT NOT NULL REFERENCES goods_receipts(id) ON DELETE CASCADE,
    purchase_order_line_id BIGINT NOT NULL REFERENCES purchase_order_lines(id),
    product_id BIGINT NOT NULL REFERENCES products(id),
    delivered_quantity NUMERIC(18,4) NOT NULL CHECK (delivered_quantity >= 0),
    accepted_quantity NUMERIC(18,4) NOT NULL CHECK (accepted_quantity >= 0),
    rejected_quantity NUMERIC(18,4) NOT NULL CHECK (rejected_quantity >= 0),
    rejection_reason VARCHAR(500),
    inventory_movement_id BIGINT REFERENCES stock_movements(id),
    CONSTRAINT uk_goods_receipt_lines_grn_po_line UNIQUE (goods_receipt_id, purchase_order_line_id),
    CONSTRAINT chk_grn_line_quantities CHECK (accepted_quantity + rejected_quantity <= delivered_quantity)
);
CREATE INDEX idx_goods_receipt_lines_grn ON goods_receipt_lines (goods_receipt_id);

CREATE TABLE procurement_approval_events (
    id BIGSERIAL PRIMARY KEY,
    document_type VARCHAR(40) NOT NULL,
    document_id BIGINT NOT NULL,
    document_reference VARCHAR(80),
    action VARCHAR(40) NOT NULL,
    actor_id BIGINT NOT NULL REFERENCES users(id),
    actor_username VARCHAR(80),
    comment VARCHAR(1000),
    action_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX idx_procurement_approval_events_doc ON procurement_approval_events (document_type, document_id, action_at DESC);
