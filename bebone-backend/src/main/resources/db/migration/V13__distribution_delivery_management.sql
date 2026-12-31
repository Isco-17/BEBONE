-- Milestone 7: Distribution & Delivery Management

INSERT INTO permissions (code, description) VALUES
    ('distribution:read', 'View fulfilment tasks, consignments, delivery attempts, returns and distribution reports'),
    ('distribution:manage', 'Create and manage fulfilment tasks, consignments and distribution exceptions'),
    ('distribution:dispatch', 'Confirm dispatch and post stock issues for consignments'),
    ('distribution:deliver', 'Record delivery attempts and proof-of-delivery metadata'),
    ('distribution:return', 'Open, receive and inspect customer returns'),
    ('distribution:return_post', 'Post accepted restockable return quantities to inventory')
ON CONFLICT (code) DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.code IN (
    'distribution:read','distribution:manage','distribution:dispatch','distribution:deliver','distribution:return','distribution:return_post'
)
WHERE r.code = 'SYSTEM_ADMINISTRATOR'
ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.code IN ('distribution:read','distribution:manage','distribution:dispatch','distribution:return_post')
WHERE r.code = 'GENERAL_MANAGER'
ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.code IN ('distribution:read','distribution:manage','distribution:dispatch','distribution:deliver','distribution:return')
WHERE r.code = 'INVENTORY_OFFICER'
ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.code IN ('distribution:read')
WHERE r.code IN ('SALES_OFFICER', 'AUDITOR', 'SALES_MANAGER')
ON CONFLICT DO NOTHING;

CREATE TABLE fulfilment_tasks (
    id BIGSERIAL PRIMARY KEY,
    task_number VARCHAR(80) NOT NULL,
    sales_order_id BIGINT NOT NULL REFERENCES sales_orders(id),
    warehouse_id BIGINT NOT NULL REFERENCES warehouses(id),
    status VARCHAR(30) NOT NULL DEFAULT 'PENDING' CHECK (status IN (
        'PENDING','RELEASED','PICKING','PICKED','PARTIALLY_PICKED','PACKED','PARTIALLY_PACKED','CANCELLED','COMPLETED'
    )),
    assigned_to BIGINT REFERENCES users(id),
    notes VARCHAR(1000),
    created_by BIGINT NOT NULL REFERENCES users(id),
    released_by BIGINT REFERENCES users(id),
    released_at TIMESTAMPTZ,
    completed_at TIMESTAMPTZ,
    cancelled_by BIGINT REFERENCES users(id),
    cancelled_at TIMESTAMPTZ,
    cancel_reason VARCHAR(1000),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_fulfilment_tasks_number UNIQUE (task_number)
);
CREATE INDEX idx_fulfilment_tasks_order ON fulfilment_tasks (sales_order_id);
CREATE INDEX idx_fulfilment_tasks_warehouse ON fulfilment_tasks (warehouse_id, status);
CREATE INDEX idx_fulfilment_tasks_status ON fulfilment_tasks (status, created_at DESC);

CREATE TABLE fulfilment_task_lines (
    id BIGSERIAL PRIMARY KEY,
    fulfilment_task_id BIGINT NOT NULL REFERENCES fulfilment_tasks(id) ON DELETE CASCADE,
    sales_order_line_id BIGINT NOT NULL REFERENCES sales_order_lines(id),
    product_id BIGINT NOT NULL REFERENCES products(id),
    unit_of_measure_id BIGINT NOT NULL REFERENCES units_of_measure(id),
    requested_quantity NUMERIC(18,4) NOT NULL CHECK (requested_quantity > 0),
    picked_quantity NUMERIC(18,4) NOT NULL DEFAULT 0 CHECK (picked_quantity >= 0),
    packed_quantity NUMERIC(18,4) NOT NULL DEFAULT 0 CHECK (packed_quantity >= 0),
    dispatched_quantity NUMERIC(18,4) NOT NULL DEFAULT 0 CHECK (dispatched_quantity >= 0),
    shortage_quantity NUMERIC(18,4) NOT NULL DEFAULT 0 CHECK (shortage_quantity >= 0),
    notes VARCHAR(500),
    CONSTRAINT uk_fulfilment_task_line_order_line UNIQUE (fulfilment_task_id, sales_order_line_id),
    CONSTRAINT chk_fulfilment_task_line_picked CHECK (picked_quantity <= requested_quantity),
    CONSTRAINT chk_fulfilment_task_line_packed CHECK (packed_quantity <= picked_quantity),
    CONSTRAINT chk_fulfilment_task_line_dispatched CHECK (dispatched_quantity <= packed_quantity)
);
CREATE INDEX idx_fulfilment_task_lines_task ON fulfilment_task_lines (fulfilment_task_id);
CREATE INDEX idx_fulfilment_task_lines_product ON fulfilment_task_lines (product_id);

CREATE TABLE consignments (
    id BIGSERIAL PRIMARY KEY,
    consignment_number VARCHAR(80) NOT NULL,
    sales_order_id BIGINT NOT NULL REFERENCES sales_orders(id),
    warehouse_id BIGINT NOT NULL REFERENCES warehouses(id),
    fulfilment_task_id BIGINT REFERENCES fulfilment_tasks(id),
    status VARCHAR(30) NOT NULL DEFAULT 'DRAFT' CHECK (status IN (
        'DRAFT','READY_FOR_DISPATCH','DISPATCHED','IN_TRANSIT','PARTIALLY_DELIVERED','DELIVERED','FAILED','CANCELLED','CLOSED'
    )),
    carrier_name VARCHAR(160),
    vehicle_reference VARCHAR(120),
    driver_name VARCHAR(160),
    driver_contact VARCHAR(80),
    destination_address VARCHAR(500),
    dispatch_notes VARCHAR(1000),
    dispatch_reference VARCHAR(120),
    created_by BIGINT NOT NULL REFERENCES users(id),
    dispatched_by BIGINT REFERENCES users(id),
    dispatched_at TIMESTAMPTZ,
    closed_by BIGINT REFERENCES users(id),
    closed_at TIMESTAMPTZ,
    close_reason VARCHAR(1000),
    cancelled_by BIGINT REFERENCES users(id),
    cancelled_at TIMESTAMPTZ,
    cancel_reason VARCHAR(1000),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_consignments_number UNIQUE (consignment_number)
);
CREATE INDEX idx_consignments_order ON consignments (sales_order_id);
CREATE INDEX idx_consignments_warehouse ON consignments (warehouse_id, status);
CREATE INDEX idx_consignments_status ON consignments (status, created_at DESC);

CREATE TABLE consignment_lines (
    id BIGSERIAL PRIMARY KEY,
    consignment_id BIGINT NOT NULL REFERENCES consignments(id) ON DELETE CASCADE,
    fulfilment_task_line_id BIGINT REFERENCES fulfilment_task_lines(id),
    sales_order_line_id BIGINT NOT NULL REFERENCES sales_order_lines(id),
    product_id BIGINT NOT NULL REFERENCES products(id),
    unit_of_measure_id BIGINT NOT NULL REFERENCES units_of_measure(id),
    quantity NUMERIC(18,4) NOT NULL CHECK (quantity > 0),
    dispatched_quantity NUMERIC(18,4) NOT NULL DEFAULT 0 CHECK (dispatched_quantity >= 0),
    delivered_quantity NUMERIC(18,4) NOT NULL DEFAULT 0 CHECK (delivered_quantity >= 0),
    notes VARCHAR(500),
    CONSTRAINT chk_consignment_line_dispatched CHECK (dispatched_quantity <= quantity),
    CONSTRAINT chk_consignment_line_delivered CHECK (delivered_quantity <= dispatched_quantity)
);
CREATE INDEX idx_consignment_lines_consignment ON consignment_lines (consignment_id);
CREATE INDEX idx_consignment_lines_order_line ON consignment_lines (sales_order_line_id);

CREATE TABLE delivery_attempts (
    id BIGSERIAL PRIMARY KEY,
    consignment_id BIGINT NOT NULL REFERENCES consignments(id) ON DELETE CASCADE,
    attempt_number INTEGER NOT NULL,
    status VARCHAR(30) NOT NULL CHECK (status IN ('SCHEDULED','IN_PROGRESS','SUCCESSFUL','PARTIAL','FAILED','REFUSED','RESCHEDULED')),
    attempted_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    outcome_notes VARCHAR(1000),
    failure_reason VARCHAR(500),
    recipient_name VARCHAR(160),
    recipient_reference VARCHAR(160),
    recorded_by BIGINT NOT NULL REFERENCES users(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_delivery_attempt_number UNIQUE (consignment_id, attempt_number)
);
CREATE INDEX idx_delivery_attempts_consignment ON delivery_attempts (consignment_id, attempted_at DESC);

CREATE TABLE delivery_attempt_lines (
    id BIGSERIAL PRIMARY KEY,
    delivery_attempt_id BIGINT NOT NULL REFERENCES delivery_attempts(id) ON DELETE CASCADE,
    consignment_line_id BIGINT NOT NULL REFERENCES consignment_lines(id),
    delivered_quantity NUMERIC(18,4) NOT NULL DEFAULT 0 CHECK (delivered_quantity >= 0),
    undelivered_quantity NUMERIC(18,4) NOT NULL DEFAULT 0 CHECK (undelivered_quantity >= 0),
    notes VARCHAR(500),
    CONSTRAINT uk_delivery_attempt_line UNIQUE (delivery_attempt_id, consignment_line_id)
);
CREATE INDEX idx_delivery_attempt_lines_attempt ON delivery_attempt_lines (delivery_attempt_id);

CREATE TABLE proof_of_delivery (
    id BIGSERIAL PRIMARY KEY,
    consignment_id BIGINT NOT NULL REFERENCES consignments(id) ON DELETE CASCADE,
    delivery_attempt_id BIGINT REFERENCES delivery_attempts(id) ON DELETE SET NULL,
    evidence_type VARCHAR(60) NOT NULL,
    evidence_reference VARCHAR(500) NOT NULL,
    recipient_name VARCHAR(160),
    recipient_contact VARCHAR(120),
    captured_at TIMESTAMPTZ,
    notes VARCHAR(1000),
    recorded_by BIGINT NOT NULL REFERENCES users(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX idx_proof_of_delivery_consignment ON proof_of_delivery (consignment_id, created_at DESC);

CREATE TABLE return_cases (
    id BIGSERIAL PRIMARY KEY,
    return_number VARCHAR(80) NOT NULL,
    sales_order_id BIGINT NOT NULL REFERENCES sales_orders(id),
    consignment_id BIGINT REFERENCES consignments(id),
    customer_id BIGINT NOT NULL REFERENCES customers(id),
    warehouse_id BIGINT NOT NULL REFERENCES warehouses(id),
    status VARCHAR(30) NOT NULL DEFAULT 'REQUESTED' CHECK (status IN (
        'REQUESTED','RECEIVED','UNDER_INSPECTION','PARTIALLY_ACCEPTED','ACCEPTED','REJECTED','CLOSED'
    )),
    reason VARCHAR(1000) NOT NULL,
    notes VARCHAR(1000),
    created_by BIGINT NOT NULL REFERENCES users(id),
    received_by BIGINT REFERENCES users(id),
    received_at TIMESTAMPTZ,
    inspected_by BIGINT REFERENCES users(id),
    inspected_at TIMESTAMPTZ,
    posted_by BIGINT REFERENCES users(id),
    posted_at TIMESTAMPTZ,
    closed_by BIGINT REFERENCES users(id),
    closed_at TIMESTAMPTZ,
    close_reason VARCHAR(1000),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_return_cases_number UNIQUE (return_number)
);
CREATE INDEX idx_return_cases_order ON return_cases (sales_order_id);
CREATE INDEX idx_return_cases_warehouse ON return_cases (warehouse_id, status);
CREATE INDEX idx_return_cases_status ON return_cases (status, created_at DESC);

CREATE TABLE return_case_lines (
    id BIGSERIAL PRIMARY KEY,
    return_case_id BIGINT NOT NULL REFERENCES return_cases(id) ON DELETE CASCADE,
    sales_order_line_id BIGINT REFERENCES sales_order_lines(id),
    consignment_line_id BIGINT REFERENCES consignment_lines(id),
    product_id BIGINT NOT NULL REFERENCES products(id),
    unit_of_measure_id BIGINT NOT NULL REFERENCES units_of_measure(id),
    requested_quantity NUMERIC(18,4) NOT NULL CHECK (requested_quantity > 0),
    received_quantity NUMERIC(18,4) NOT NULL DEFAULT 0 CHECK (received_quantity >= 0),
    inspected_quantity NUMERIC(18,4) NOT NULL DEFAULT 0 CHECK (inspected_quantity >= 0),
    approved_restock_quantity NUMERIC(18,4) NOT NULL DEFAULT 0 CHECK (approved_restock_quantity >= 0),
    posted_restock_quantity NUMERIC(18,4) NOT NULL DEFAULT 0 CHECK (posted_restock_quantity >= 0),
    disposition VARCHAR(30) CHECK (disposition IN ('RESTOCK','QUARANTINE','REJECT','DISPOSE','OTHER')),
    condition_notes VARCHAR(1000),
    inventory_movement_id BIGINT REFERENCES stock_movements(id),
    CONSTRAINT chk_return_line_received CHECK (received_quantity <= requested_quantity),
    CONSTRAINT chk_return_line_inspected CHECK (inspected_quantity <= received_quantity),
    CONSTRAINT chk_return_line_approved CHECK (approved_restock_quantity <= inspected_quantity),
    CONSTRAINT chk_return_line_posted CHECK (posted_restock_quantity <= approved_restock_quantity)
);
CREATE INDEX idx_return_case_lines_case ON return_case_lines (return_case_id);
CREATE INDEX idx_return_case_lines_product ON return_case_lines (product_id);

CREATE TABLE distribution_audit_events (
    id BIGSERIAL PRIMARY KEY,
    entity_type VARCHAR(60) NOT NULL,
    entity_id BIGINT NOT NULL,
    entity_reference VARCHAR(80),
    action VARCHAR(60) NOT NULL,
    actor_id BIGINT NOT NULL REFERENCES users(id),
    actor_username VARCHAR(80),
    details VARCHAR(2000),
    action_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX idx_distribution_audit_events_entity ON distribution_audit_events (entity_type, entity_id, action_at DESC);
