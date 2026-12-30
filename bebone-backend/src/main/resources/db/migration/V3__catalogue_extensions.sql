ALTER TABLE categories ADD COLUMN parent_id BIGINT REFERENCES categories(id);
ALTER TABLE categories ADD COLUMN active BOOLEAN NOT NULL DEFAULT TRUE;

ALTER TABLE units_of_measure ADD COLUMN dimension VARCHAR(40);

ALTER TABLE products ADD COLUMN tracking_policy VARCHAR(30) NOT NULL DEFAULT 'NONE'
    CHECK (tracking_policy IN ('NONE', 'BATCH', 'LOT', 'EXPIRY'));
ALTER TABLE products ADD COLUMN low_stock_threshold NUMERIC(18, 4);

CREATE UNIQUE INDEX uk_products_sku_lower ON products (LOWER(sku));
CREATE UNIQUE INDEX uk_categories_code_lower ON categories (LOWER(code));
CREATE UNIQUE INDEX uk_uom_code_lower ON units_of_measure (LOWER(code));
CREATE UNIQUE INDEX uk_locations_code_lower ON locations (LOWER(code));
CREATE UNIQUE INDEX uk_warehouses_code_lower ON warehouses (LOWER(code));
CREATE UNIQUE INDEX uk_users_username_lower ON users (LOWER(username));
