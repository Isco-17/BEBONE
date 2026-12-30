CREATE TABLE customers (
    id BIGSERIAL PRIMARY KEY,
    customer_code VARCHAR(40) NOT NULL,
    name VARCHAR(180) NOT NULL,
    customer_type VARCHAR(30) NOT NULL DEFAULT 'BUSINESS',
    contact_person VARCHAR(120),
    phone VARCHAR(40),
    email VARCHAR(160),
    address VARCHAR(500),
    tax_identifier VARCHAR(80),
    credit_limit NUMERIC(19,4),
    notes VARCHAR(1000),
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'INACTIVE')),
    created_by BIGINT REFERENCES users(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_customers_code UNIQUE (customer_code)
);
CREATE UNIQUE INDEX uk_customers_tax_identifier_lower ON customers (LOWER(tax_identifier)) WHERE tax_identifier IS NOT NULL;
CREATE INDEX idx_customers_name ON customers (LOWER(name));
CREATE INDEX idx_customers_status ON customers (status);

CREATE TABLE price_lists (
    id BIGSERIAL PRIMARY KEY,
    code VARCHAR(40) NOT NULL,
    name VARCHAR(180) NOT NULL,
    currency_code VARCHAR(10) NOT NULL,
    valid_from DATE,
    valid_to DATE,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'INACTIVE')),
    notes VARCHAR(1000),
    created_by BIGINT REFERENCES users(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_price_lists_code UNIQUE (code),
    CONSTRAINT chk_price_lists_dates CHECK (valid_to IS NULL OR valid_from IS NULL OR valid_to >= valid_from)
);

CREATE TABLE product_prices (
    id BIGSERIAL PRIMARY KEY,
    price_list_id BIGINT NOT NULL REFERENCES price_lists(id) ON DELETE CASCADE,
    product_id BIGINT NOT NULL REFERENCES products(id),
    unit_price NUMERIC(19,4) NOT NULL CHECK (unit_price >= 0),
    valid_from DATE,
    valid_to DATE,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'INACTIVE')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT chk_product_prices_dates CHECK (valid_to IS NULL OR valid_from IS NULL OR valid_to >= valid_from)
);
CREATE INDEX idx_product_prices_lookup ON product_prices (price_list_id, product_id, status);
CREATE UNIQUE INDEX uk_product_prices_active_window ON product_prices (price_list_id, product_id, COALESCE(valid_from, DATE '0001-01-01'), COALESCE(valid_to, DATE '9999-12-31'))
    WHERE status = 'ACTIVE';

CREATE TABLE sales_orders (
    id BIGSERIAL PRIMARY KEY,
    order_number VARCHAR(80) NOT NULL,
    customer_id BIGINT NOT NULL REFERENCES customers(id),
    warehouse_id BIGINT NOT NULL REFERENCES warehouses(id),
    price_list_id BIGINT REFERENCES price_lists(id),
    status VARCHAR(30) NOT NULL DEFAULT 'DRAFT' CHECK (status IN (
        'DRAFT', 'SUBMITTED', 'RETURNED', 'APPROVED', 'REJECTED', 'CANCELLED', 'PARTIALLY_FULFILLED', 'FULFILLED', 'CLOSED'
    )),
    order_date DATE NOT NULL,
    currency_code VARCHAR(10) NOT NULL,
    subtotal NUMERIC(19,4) NOT NULL DEFAULT 0,
    discount_total NUMERIC(19,4) NOT NULL DEFAULT 0 CHECK (discount_total >= 0),
    tax_rate_percent NUMERIC(7,4) NOT NULL DEFAULT 0 CHECK (tax_rate_percent >= 0 AND tax_rate_percent <= 100),
    tax_amount NUMERIC(19,4) NOT NULL DEFAULT 0,
    grand_total NUMERIC(19,4) NOT NULL DEFAULT 0,
    notes VARCHAR(1000),
    source_reference VARCHAR(120),
    created_by BIGINT NOT NULL REFERENCES users(id),
    approved_by BIGINT REFERENCES users(id),
    approved_at TIMESTAMPTZ,
    submitted_at TIMESTAMPTZ,
    cancelled_by BIGINT REFERENCES users(id),
    cancelled_at TIMESTAMPTZ,
    cancel_reason VARCHAR(1000),
    fulfilled_at TIMESTAMPTZ,
    closed_by BIGINT REFERENCES users(id),
    closed_at TIMESTAMPTZ,
    close_reason VARCHAR(1000),
    amendment_count INTEGER NOT NULL DEFAULT 0 CHECK (amendment_count >= 0),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_sales_orders_number UNIQUE (order_number)
);
CREATE INDEX idx_sales_orders_customer ON sales_orders (customer_id);
CREATE INDEX idx_sales_orders_status ON sales_orders (status);
CREATE INDEX idx_sales_orders_warehouse ON sales_orders (warehouse_id);
CREATE INDEX idx_sales_orders_date ON sales_orders (order_date DESC);

CREATE TABLE sales_order_lines (
    id BIGSERIAL PRIMARY KEY,
    sales_order_id BIGINT NOT NULL REFERENCES sales_orders(id) ON DELETE CASCADE,
    product_id BIGINT NOT NULL REFERENCES products(id),
    ordered_quantity NUMERIC(18,4) NOT NULL CHECK (ordered_quantity > 0),
    fulfilled_quantity NUMERIC(18,4) NOT NULL DEFAULT 0 CHECK (fulfilled_quantity >= 0),
    unit_of_measure_id BIGINT NOT NULL REFERENCES units_of_measure(id),
    unit_price NUMERIC(19,4) NOT NULL CHECK (unit_price >= 0),
    discount_amount NUMERIC(19,4) NOT NULL DEFAULT 0 CHECK (discount_amount >= 0),
    tax_amount NUMERIC(19,4) NOT NULL DEFAULT 0,
    line_total NUMERIC(19,4) NOT NULL DEFAULT 0,
    notes VARCHAR(500),
    CONSTRAINT uk_sales_order_lines_order_product UNIQUE (sales_order_id, product_id)
);
CREATE INDEX idx_sales_order_lines_product ON sales_order_lines (product_id);

CREATE TABLE sales_order_approval_events (
    id BIGSERIAL PRIMARY KEY,
    sales_order_id BIGINT NOT NULL REFERENCES sales_orders(id) ON DELETE CASCADE,
    action VARCHAR(40) NOT NULL,
    actor_id BIGINT NOT NULL REFERENCES users(id),
    actor_username VARCHAR(80),
    comment VARCHAR(1000),
    action_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX idx_sales_order_approval_events_order ON sales_order_approval_events (sales_order_id, action_at);

INSERT INTO permissions (code, description) VALUES
    ('sales:read', 'View customers, price lists, sales orders and sales reports'),
    ('sales:customer_manage', 'Create and update customer records'),
    ('sales:price_manage', 'Manage price lists and product prices'),
    ('sales:order', 'Create, edit and submit sales orders'),
    ('sales:approve', 'Approve, reject or return sales orders'),
    ('sales:fulfill', 'Record sales order fulfilment/close actions')
ON CONFLICT (code) DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.code IN ('sales:read','sales:customer_manage','sales:price_manage','sales:order','sales:approve','sales:fulfill')
WHERE r.code = 'SYSTEM_ADMINISTRATOR'
ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.code IN ('sales:read','sales:approve')
WHERE r.code = 'GENERAL_MANAGER'
ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.code IN ('sales:read','sales:customer_manage','sales:order')
WHERE r.code = 'SALES_OFFICER'
ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.code IN ('sales:read','sales:price_manage','sales:approve')
WHERE r.code = 'SALES_MANAGER'
ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.code IN ('sales:read','sales:fulfill')
WHERE r.code = 'INVENTORY_OFFICER'
ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.code IN ('sales:read')
WHERE r.code IN ('FINANCE_OFFICER', 'AUDITOR')
ON CONFLICT DO NOTHING;
