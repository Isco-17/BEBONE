CREATE TABLE inventory_lots (
    id BIGSERIAL PRIMARY KEY,
    product_id BIGINT NOT NULL REFERENCES products(id),
    warehouse_id BIGINT NOT NULL REFERENCES warehouses(id),
    lot_number VARCHAR(80) NOT NULL,
    expiry_date DATE,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'QUARANTINED')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_inventory_lots_product_warehouse_lot UNIQUE (product_id, warehouse_id, lot_number)
);
CREATE UNIQUE INDEX uk_inventory_lots_lower ON inventory_lots (product_id, warehouse_id, LOWER(lot_number));
CREATE INDEX idx_inventory_lots_product ON inventory_lots (product_id, warehouse_id);
CREATE INDEX idx_inventory_lots_expiry ON inventory_lots (expiry_date) WHERE expiry_date IS NOT NULL;

ALTER TABLE stock_balances ADD COLUMN lot_id BIGINT REFERENCES inventory_lots(id);
ALTER TABLE stock_balances DROP CONSTRAINT uk_stock_balances_product_warehouse;
CREATE UNIQUE INDEX uk_stock_balances_no_lot ON stock_balances (product_id, warehouse_id) WHERE lot_id IS NULL;
CREATE UNIQUE INDEX uk_stock_balances_with_lot ON stock_balances (product_id, warehouse_id, lot_id) WHERE lot_id IS NOT NULL;
CREATE INDEX idx_stock_balances_lot ON stock_balances (lot_id);

ALTER TABLE stock_movements ADD COLUMN lot_id BIGINT REFERENCES inventory_lots(id);
ALTER TABLE stock_movements ADD COLUMN source_uom_id BIGINT REFERENCES units_of_measure(id);
ALTER TABLE stock_movements ADD COLUMN source_quantity NUMERIC(18, 4)
    CHECK (source_quantity IS NULL OR source_quantity > 0);
CREATE INDEX idx_stock_movements_lot ON stock_movements (lot_id);

ALTER TABLE stock_transfer_lines ADD COLUMN lot_id BIGINT REFERENCES inventory_lots(id);
ALTER TABLE stock_transfer_lines ADD COLUMN uom_id BIGINT REFERENCES units_of_measure(id);
ALTER TABLE stock_transfer_lines ADD COLUMN source_quantity NUMERIC(18, 4)
    CHECK (source_quantity IS NULL OR source_quantity > 0);

ALTER TABLE stock_count_lines ADD COLUMN lot_id BIGINT REFERENCES inventory_lots(id);
ALTER TABLE stock_count_lines ADD COLUMN variance_reason VARCHAR(500);
ALTER TABLE stock_count_lines DROP CONSTRAINT uk_stock_count_lines_count_product;
CREATE UNIQUE INDEX uk_stock_count_lines_no_lot ON stock_count_lines (stock_count_id, product_id) WHERE lot_id IS NULL;
CREATE UNIQUE INDEX uk_stock_count_lines_with_lot ON stock_count_lines (stock_count_id, product_id, lot_id) WHERE lot_id IS NOT NULL;

ALTER TABLE stock_transfers ALTER COLUMN posted_at DROP NOT NULL;
ALTER TABLE stock_transfers DROP CONSTRAINT IF EXISTS stock_transfers_status_check;
ALTER TABLE stock_transfers ADD CONSTRAINT chk_stock_transfers_status CHECK (status IN (
    'DRAFT', 'PENDING_APPROVAL', 'APPROVED', 'POSTED', 'CANCELLED', 'REJECTED'
));
ALTER TABLE stock_transfers ADD COLUMN approval_comments VARCHAR(500);
ALTER TABLE stock_transfers ADD COLUMN submitted_at TIMESTAMPTZ;
ALTER TABLE stock_transfers ADD COLUMN approved_at TIMESTAMPTZ;
ALTER TABLE stock_transfers ADD COLUMN rejected_by BIGINT REFERENCES users(id);
ALTER TABLE stock_transfers ADD COLUMN rejection_reason VARCHAR(500);

ALTER TABLE stock_counts DROP CONSTRAINT IF EXISTS stock_counts_status_check;
ALTER TABLE stock_counts ADD CONSTRAINT chk_stock_counts_status CHECK (status IN (
    'DRAFT', 'SUBMITTED', 'POSTED', 'CANCELLED', 'REJECTED'
));
ALTER TABLE stock_counts ADD COLUMN approval_comments VARCHAR(1000);
ALTER TABLE stock_counts ADD COLUMN rejected_by BIGINT REFERENCES users(id);
ALTER TABLE stock_counts ADD COLUMN rejection_reason VARCHAR(500);

CREATE TABLE inventory_approval_events (
    id BIGSERIAL PRIMARY KEY,
    entity_type VARCHAR(40) NOT NULL,
    entity_id BIGINT NOT NULL,
    entity_reference VARCHAR(80) NOT NULL,
    action VARCHAR(40) NOT NULL,
    actor_id BIGINT NOT NULL REFERENCES users(id),
    comments VARCHAR(1000),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX idx_inventory_approval_events_entity ON inventory_approval_events (entity_type, entity_id, created_at DESC);

CREATE TABLE product_uom_conversions (
    id BIGSERIAL PRIMARY KEY,
    product_id BIGINT NOT NULL REFERENCES products(id),
    from_uom_id BIGINT NOT NULL REFERENCES units_of_measure(id),
    to_uom_id BIGINT NOT NULL REFERENCES units_of_measure(id),
    factor NUMERIC(18, 6) NOT NULL CHECK (factor > 0),
    effective_from TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    CONSTRAINT uk_product_uom_conversions UNIQUE (product_id, from_uom_id, to_uom_id, effective_from),
    CONSTRAINT chk_product_uom_conversions_distinct CHECK (from_uom_id <> to_uom_id)
);
CREATE INDEX idx_product_uom_conversions_lookup
    ON product_uom_conversions (product_id, from_uom_id, to_uom_id, effective_from DESC);

ALTER TABLE goods_receipt_lines ADD COLUMN lot_id BIGINT REFERENCES inventory_lots(id);
ALTER TABLE goods_receipt_lines ADD COLUMN lot_number VARCHAR(80);
ALTER TABLE goods_receipt_lines ADD COLUMN expiry_date DATE;
