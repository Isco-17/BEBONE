ALTER TABLE suppliers ADD COLUMN business_identifier VARCHAR(80);
CREATE UNIQUE INDEX uk_suppliers_business_identifier_lower ON suppliers (LOWER(business_identifier))
    WHERE business_identifier IS NOT NULL;

CREATE TABLE supplier_products (
    id BIGSERIAL PRIMARY KEY,
    supplier_id BIGINT NOT NULL REFERENCES suppliers(id) ON DELETE CASCADE,
    product_id BIGINT NOT NULL REFERENCES products(id),
    supplier_product_code VARCHAR(60),
    lead_time_days INTEGER CHECK (lead_time_days IS NULL OR lead_time_days >= 0),
    preferred_flag BOOLEAN NOT NULL DEFAULT FALSE,
    notes VARCHAR(500),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_supplier_products_supplier_product UNIQUE (supplier_id, product_id)
);
CREATE INDEX idx_supplier_products_product ON supplier_products (product_id);
CREATE UNIQUE INDEX uk_supplier_products_code ON supplier_products (supplier_id, LOWER(supplier_product_code))
    WHERE supplier_product_code IS NOT NULL;

ALTER TABLE units_of_measure
    ADD COLUMN conversion_factor_to_base NUMERIC(18,6) NOT NULL DEFAULT 1
    CHECK (conversion_factor_to_base > 0);

ALTER TABLE purchase_orders
    ADD COLUMN tax_rate_percent NUMERIC(7,4) NOT NULL DEFAULT 0
        CHECK (tax_rate_percent >= 0 AND tax_rate_percent <= 100),
    ADD COLUMN amendment_count INTEGER NOT NULL DEFAULT 0 CHECK (amendment_count >= 0),
    ADD COLUMN closed_by BIGINT REFERENCES users(id),
    ADD COLUMN closed_at TIMESTAMPTZ,
    ADD COLUMN close_reason VARCHAR(1000),
    ADD COLUMN supplier_invoice_reference VARCHAR(120);

ALTER TABLE purchase_order_lines
    ADD COLUMN line_status VARCHAR(30) NOT NULL DEFAULT 'OPEN'
        CHECK (line_status IN ('OPEN', 'PARTIALLY_RECEIVED', 'RECEIVED', 'CANCELLED'));

ALTER TABLE goods_receipts
    ADD COLUMN supplier_invoice_reference VARCHAR(120),
    ADD COLUMN over_delivery_override BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN override_reason VARCHAR(1000),
    ADD COLUMN reversed_by BIGINT REFERENCES users(id),
    ADD COLUMN reversed_at TIMESTAMPTZ,
    ADD COLUMN reversal_of_id BIGINT REFERENCES goods_receipts(id);

ALTER TABLE goods_receipt_lines
    ADD COLUMN uom_id BIGINT REFERENCES units_of_measure(id),
    ADD COLUMN base_quantity NUMERIC(18,4),
    ADD COLUMN reversal_movement_id BIGINT REFERENCES stock_movements(id);

ALTER TABLE procurement_approval_events ADD COLUMN stage VARCHAR(40);

CREATE OR REPLACE FUNCTION bebone_prevent_posted_grn_mutation() RETURNS trigger AS $$
BEGIN
    IF OLD.status IN ('POSTED', 'REVERSED') THEN
        IF TG_OP = 'DELETE' THEN
            RAISE EXCEPTION 'Posted goods receipts are immutable; use reversal';
        END IF;
        IF NEW.purchase_order_id IS DISTINCT FROM OLD.purchase_order_id
           OR NEW.warehouse_id IS DISTINCT FROM OLD.warehouse_id
           OR NEW.supplier_delivery_reference IS DISTINCT FROM OLD.supplier_delivery_reference
           OR NEW.received_by IS DISTINCT FROM OLD.received_by
           OR NEW.received_at IS DISTINCT FROM OLD.received_at
           OR NEW.notes IS DISTINCT FROM OLD.notes
           OR NEW.supplier_invoice_reference IS DISTINCT FROM OLD.supplier_invoice_reference
           OR NEW.over_delivery_override IS DISTINCT FROM OLD.over_delivery_override
           OR NEW.override_reason IS DISTINCT FROM OLD.override_reason
        THEN
            RAISE EXCEPTION 'Posted goods receipts are immutable; use reversal';
        END IF;
        IF OLD.status = 'POSTED' AND NEW.status <> 'REVERSED' THEN
            RAISE EXCEPTION 'Posted goods receipt status can only change to REVERSED through reversal';
        END IF;
        IF OLD.status = 'REVERSED' AND NEW.status IS DISTINCT FROM OLD.status THEN
            RAISE EXCEPTION 'Reversed goods receipts are immutable';
        END IF;
    END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_goods_receipts_posted_immutable
    BEFORE UPDATE OR DELETE ON goods_receipts
    FOR EACH ROW EXECUTE FUNCTION bebone_prevent_posted_grn_mutation();

CREATE OR REPLACE FUNCTION bebone_prevent_posted_grn_line_mutation() RETURNS trigger AS $$
DECLARE parent_status VARCHAR(30);
BEGIN
    IF TG_OP = 'DELETE' THEN
        SELECT status INTO parent_status FROM goods_receipts WHERE id = OLD.goods_receipt_id;
    ELSE
        SELECT status INTO parent_status FROM goods_receipts WHERE id = NEW.goods_receipt_id;
    END IF;
    IF parent_status IN ('POSTED', 'REVERSED') THEN
        IF TG_OP = 'DELETE' THEN
            RAISE EXCEPTION 'Posted goods receipt lines are immutable; use reversal';
        END IF;
        IF NEW.delivered_quantity IS DISTINCT FROM OLD.delivered_quantity
           OR NEW.accepted_quantity IS DISTINCT FROM OLD.accepted_quantity
           OR NEW.rejected_quantity IS DISTINCT FROM OLD.rejected_quantity
           OR NEW.rejection_reason IS DISTINCT FROM OLD.rejection_reason
           OR NEW.uom_id IS DISTINCT FROM OLD.uom_id
           OR NEW.base_quantity IS DISTINCT FROM OLD.base_quantity
           OR NEW.purchase_order_line_id IS DISTINCT FROM OLD.purchase_order_line_id
           OR NEW.product_id IS DISTINCT FROM OLD.product_id
        THEN
            RAISE EXCEPTION 'Posted goods receipt lines are immutable; use reversal';
        END IF;
    END IF;
    IF TG_OP = 'DELETE' THEN RETURN OLD; END IF;
    RETURN NEW;
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_goods_receipt_lines_posted_immutable
    BEFORE UPDATE OR DELETE ON goods_receipt_lines
    FOR EACH ROW EXECUTE FUNCTION bebone_prevent_posted_grn_line_mutation();

INSERT INTO permissions (code, description) VALUES
    ('procurement:direct_purchase', 'Create purchase orders without a requisition under authorised direct-purchase policy'),
    ('procurement:approve_high_value', 'Approve purchase orders above the configured high-value threshold'),
    ('procurement:override', 'Authorise over-delivery overrides and posted goods receipt reversals')
ON CONFLICT (code) DO NOTHING;

INSERT INTO roles (code, name, description) VALUES
    ('PROCUREMENT_MANAGER', 'Procurement Manager / Approver', 'Approve, reject or return requisitions and purchase orders within delegated authority')
ON CONFLICT (code) DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.code IN (
    'supplier:read', 'procurement:read', 'procurement:request', 'procurement:approve'
)
WHERE r.code = 'PROCUREMENT_MANAGER'
ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.code IN ('procurement:approve_high_value', 'procurement:override')
WHERE r.code = 'GENERAL_MANAGER'
ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.code IN (
    'procurement:approve_high_value', 'procurement:override', 'procurement:direct_purchase'
)
WHERE r.code = 'SYSTEM_ADMINISTRATOR'
ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.code IN ('procurement:direct_purchase')
WHERE r.code = 'PROCUREMENT_OFFICER'
ON CONFLICT DO NOTHING;
