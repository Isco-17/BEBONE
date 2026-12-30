ALTER TABLE warehouses ADD COLUMN description VARCHAR(500);
ALTER TABLE warehouses ADD COLUMN address VARCHAR(500);

CREATE TABLE storage_locations (
    id BIGSERIAL PRIMARY KEY,
    warehouse_id BIGINT NOT NULL REFERENCES warehouses(id),
    code VARCHAR(40) NOT NULL,
    name VARCHAR(120) NOT NULL,
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_storage_locations_warehouse_code UNIQUE (warehouse_id, code)
);
CREATE UNIQUE INDEX uk_storage_locations_wh_code_lower ON storage_locations (warehouse_id, LOWER(code));
CREATE INDEX idx_storage_locations_warehouse ON storage_locations (warehouse_id);

CREATE TABLE user_warehouse_access (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    warehouse_id BIGINT NOT NULL REFERENCES warehouses(id),
    access_level VARCHAR(20) NOT NULL DEFAULT 'VIEW' CHECK (access_level IN ('VIEW', 'OPERATE')),
    active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_user_warehouse_access UNIQUE (user_id, warehouse_id)
);
CREATE INDEX idx_user_warehouse_access_user ON user_warehouse_access (user_id, active);
CREATE INDEX idx_user_warehouse_access_warehouse ON user_warehouse_access (warehouse_id, active);

CREATE TABLE stock_balances (
    id BIGSERIAL PRIMARY KEY,
    product_id BIGINT NOT NULL REFERENCES products(id),
    warehouse_id BIGINT NOT NULL REFERENCES warehouses(id),
    quantity_on_hand NUMERIC(18, 4) NOT NULL DEFAULT 0 CHECK (quantity_on_hand >= 0),
    version BIGINT NOT NULL DEFAULT 0,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_stock_balances_product_warehouse UNIQUE (product_id, warehouse_id)
);
CREATE INDEX idx_stock_balances_warehouse ON stock_balances (warehouse_id);

CREATE TABLE inventory_operations (
    id BIGSERIAL PRIMARY KEY,
    idempotency_key VARCHAR(100) NOT NULL UNIQUE,
    operation_type VARCHAR(40) NOT NULL,
    request_hash VARCHAR(64) NOT NULL,
    result_reference VARCHAR(80) NOT NULL,
    created_by BIGINT NOT NULL REFERENCES users(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE stock_transfers (
    id BIGSERIAL PRIMARY KEY,
    reference VARCHAR(80) NOT NULL UNIQUE,
    source_warehouse_id BIGINT NOT NULL REFERENCES warehouses(id),
    destination_warehouse_id BIGINT NOT NULL REFERENCES warehouses(id),
    status VARCHAR(20) NOT NULL DEFAULT 'POSTED' CHECK (status IN ('POSTED', 'CANCELLED')),
    source_reference VARCHAR(120),
    reason VARCHAR(500),
    requested_by BIGINT NOT NULL REFERENCES users(id),
    approved_by BIGINT REFERENCES users(id),
    posted_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_stock_transfers_distinct_warehouses CHECK (source_warehouse_id <> destination_warehouse_id)
);
CREATE INDEX idx_stock_transfers_source ON stock_transfers (source_warehouse_id, posted_at DESC);
CREATE INDEX idx_stock_transfers_destination ON stock_transfers (destination_warehouse_id, posted_at DESC);

CREATE TABLE stock_transfer_lines (
    id BIGSERIAL PRIMARY KEY,
    transfer_id BIGINT NOT NULL REFERENCES stock_transfers(id),
    product_id BIGINT NOT NULL REFERENCES products(id),
    quantity NUMERIC(18, 4) NOT NULL CHECK (quantity > 0),
    base_uom_id BIGINT NOT NULL REFERENCES units_of_measure(id),
    CONSTRAINT uk_stock_transfer_lines_transfer_product UNIQUE (transfer_id, product_id)
);

CREATE TABLE stock_counts (
    id BIGSERIAL PRIMARY KEY,
    reference VARCHAR(80) NOT NULL UNIQUE,
    warehouse_id BIGINT NOT NULL REFERENCES warehouses(id),
    status VARCHAR(20) NOT NULL DEFAULT 'DRAFT' CHECK (status IN ('DRAFT', 'SUBMITTED', 'POSTED', 'CANCELLED')),
    source_reference VARCHAR(120),
    notes VARCHAR(1000),
    counted_by BIGINT NOT NULL REFERENCES users(id),
    approved_by BIGINT REFERENCES users(id),
    count_date TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    posted_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX idx_stock_counts_warehouse ON stock_counts (warehouse_id, count_date DESC);

CREATE TABLE stock_count_lines (
    id BIGSERIAL PRIMARY KEY,
    stock_count_id BIGINT NOT NULL REFERENCES stock_counts(id) ON DELETE CASCADE,
    product_id BIGINT NOT NULL REFERENCES products(id),
    expected_quantity NUMERIC(18, 4) NOT NULL CHECK (expected_quantity >= 0),
    counted_quantity NUMERIC(18, 4) NOT NULL CHECK (counted_quantity >= 0),
    variance_quantity NUMERIC(18, 4) NOT NULL,
    posted_movement_id BIGINT,
    CONSTRAINT uk_stock_count_lines_count_product UNIQUE (stock_count_id, product_id)
);

CREATE TABLE warehouse_stock_thresholds (
    id BIGSERIAL PRIMARY KEY,
    warehouse_id BIGINT NOT NULL REFERENCES warehouses(id),
    product_id BIGINT NOT NULL REFERENCES products(id),
    low_stock_threshold NUMERIC(18, 4) NOT NULL CHECK (low_stock_threshold >= 0),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_warehouse_stock_thresholds UNIQUE (warehouse_id, product_id)
);

ALTER TABLE stock_movements RENAME COLUMN quantity TO quantity_delta;
ALTER TABLE stock_movements RENAME COLUMN uom_id TO base_uom_id;
ALTER TABLE stock_movements RENAME COLUMN source_ref TO source_reference;
ALTER TABLE stock_movements RENAME COLUMN posted_at TO created_at;

ALTER TABLE stock_movements ADD COLUMN reference VARCHAR(80);
ALTER TABLE stock_movements ADD COLUMN status VARCHAR(20) NOT NULL DEFAULT 'POSTED'
    CHECK (status IN ('POSTED', 'QUARANTINED'));
ALTER TABLE stock_movements ADD COLUMN created_by BIGINT REFERENCES users(id);
ALTER TABLE stock_movements ADD COLUMN reversal_of_id BIGINT REFERENCES stock_movements(id);
ALTER TABLE stock_movements ADD COLUMN transfer_id BIGINT REFERENCES stock_transfers(id);
ALTER TABLE stock_movements ADD COLUMN storage_location_id BIGINT REFERENCES storage_locations(id);
ALTER TABLE stock_movements ADD COLUMN disposition VARCHAR(30);

UPDATE stock_movements SET reference = 'LEGACY-MOV-' || id WHERE reference IS NULL;
UPDATE stock_movements SET created_by = actor_id WHERE created_by IS NULL;

ALTER TABLE stock_movements ALTER COLUMN reference SET NOT NULL;
ALTER TABLE stock_movements ALTER COLUMN created_by SET NOT NULL;
ALTER TABLE stock_movements ALTER COLUMN base_uom_id SET NOT NULL;
ALTER TABLE stock_movements ADD CONSTRAINT uk_stock_movements_reference UNIQUE (reference);
ALTER TABLE stock_movements ADD CONSTRAINT chk_stock_movements_nonzero_delta CHECK (quantity_delta <> 0);
ALTER TABLE stock_movements ADD CONSTRAINT chk_stock_movements_type CHECK (movement_type IN (
    'RECEIPT', 'ISSUE', 'TRANSFER_OUT', 'TRANSFER_IN', 'RETURN', 'ADJUSTMENT',
    'COUNT_VARIANCE', 'REVERSAL', 'OPENING_BALANCE'
));
CREATE UNIQUE INDEX uk_stock_movements_reversal_of ON stock_movements (reversal_of_id)
    WHERE reversal_of_id IS NOT NULL;
CREATE INDEX idx_stock_movements_warehouse_product ON stock_movements (warehouse_id, product_id, created_at DESC);
CREATE INDEX idx_stock_movements_created_at ON stock_movements (created_at DESC);
CREATE INDEX idx_stock_movements_type ON stock_movements (movement_type);
CREATE INDEX idx_stock_movements_source_reference ON stock_movements (source_reference);

ALTER TABLE stock_count_lines ADD CONSTRAINT fk_stock_count_lines_movement
    FOREIGN KEY (posted_movement_id) REFERENCES stock_movements(id);

CREATE OR REPLACE FUNCTION bebone_prevent_stock_movement_mutation() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'stock_movements is append-only; correct errors through reversal or adjustment';
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_stock_movements_immutable
    BEFORE UPDATE OR DELETE ON stock_movements
    FOR EACH ROW EXECUTE FUNCTION bebone_prevent_stock_movement_mutation();
