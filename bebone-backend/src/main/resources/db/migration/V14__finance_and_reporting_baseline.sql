CREATE TABLE invoices (
    id BIGSERIAL PRIMARY KEY,
    invoice_number VARCHAR(80) NOT NULL,
    sales_order_id BIGINT NOT NULL REFERENCES sales_orders(id),
    invoice_date DATE NOT NULL,
    due_date DATE,
    amount NUMERIC(19,4) NOT NULL CHECK (amount >= 0),
    currency_code VARCHAR(10) NOT NULL,
    source_system VARCHAR(80) NOT NULL,
    external_reference VARCHAR(120),
    status VARCHAR(30) NOT NULL DEFAULT 'ISSUED' CHECK (status IN ('DRAFT', 'ISSUED', 'VOID')),
    reconciliation_status VARCHAR(30) NOT NULL DEFAULT 'UNRECONCILED'
        CHECK (reconciliation_status IN ('UNRECONCILED', 'RECONCILED')),
    notes VARCHAR(1000),
    created_by BIGINT NOT NULL REFERENCES users(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_invoices_number UNIQUE (invoice_number),
    CONSTRAINT chk_invoices_dates CHECK (due_date IS NULL OR due_date >= invoice_date)
);
CREATE UNIQUE INDEX uk_invoices_external_reference ON invoices (LOWER(external_reference))
    WHERE external_reference IS NOT NULL;
CREATE INDEX idx_invoices_sales_order ON invoices (sales_order_id);
CREATE INDEX idx_invoices_date ON invoices (invoice_date DESC);

CREATE TABLE payment_references (
    id BIGSERIAL PRIMARY KEY,
    invoice_id BIGINT REFERENCES invoices(id),
    external_reference VARCHAR(120) NOT NULL,
    amount NUMERIC(19,4) NOT NULL CHECK (amount > 0),
    currency_code VARCHAR(10) NOT NULL,
    payment_date DATE NOT NULL,
    source VARCHAR(80) NOT NULL,
    reconciliation_status VARCHAR(30) NOT NULL DEFAULT 'UNRECONCILED'
        CHECK (reconciliation_status IN ('UNRECONCILED', 'RECONCILED', 'EXCLUDED')),
    notes VARCHAR(1000),
    created_by BIGINT NOT NULL REFERENCES users(id),
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT uk_payment_references_external UNIQUE (external_reference)
);
CREATE INDEX idx_payment_references_invoice ON payment_references (invoice_id);
CREATE INDEX idx_payment_references_date ON payment_references (payment_date DESC);

INSERT INTO permissions (code, description) VALUES
    ('finance:read', 'View authorised invoice and payment references within the approved finance boundary'),
    ('finance:manage', 'Record invoice and payment references and reconcile where the finance boundary is approved')
ON CONFLICT (code) DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.code = 'finance:read'
WHERE r.code IN ('SYSTEM_ADMINISTRATOR', 'GENERAL_MANAGER', 'FINANCE_OFFICER', 'AUDITOR')
ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.code = 'finance:manage'
WHERE r.code = 'FINANCE_OFFICER'
ON CONFLICT DO NOTHING;
