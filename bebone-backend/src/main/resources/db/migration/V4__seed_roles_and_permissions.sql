INSERT INTO permissions (code, description) VALUES
    ('catalog:read', 'View products, categories and units of measure'),
    ('catalog:write', 'Create, update and deactivate products'),
    ('catalog:manage', 'Maintain categories and units of measure'),
    ('location:read', 'View permitted locations and warehouses'),
    ('location:manage', 'Maintain locations and warehouses'),
    ('user:read', 'List users and role assignments'),
    ('user:manage', 'Create, update, deactivate and assign roles to users'),
    ('role:read', 'View roles and permissions'),
    ('audit:read', 'Search audit events')
ON CONFLICT (code) DO NOTHING;

INSERT INTO roles (code, name, description) VALUES
    ('SYSTEM_ADMINISTRATOR', 'System Administrator', 'Manages users, roles, configuration and master data'),
    ('GENERAL_MANAGER', 'General Manager', 'Company-wide read access and designated exception approvals'),
    ('INVENTORY_OFFICER', 'Inventory/Warehouse Officer', 'Warehouse operations within assigned locations'),
    ('SALES_OFFICER', 'Sales Officer', 'Customer records and sales order capture'),
    ('SALES_MANAGER', 'Sales Manager', 'Sales approvals within delegated authority'),
    ('PROCUREMENT_OFFICER', 'Procurement Officer', 'Suppliers, purchase orders and receiving'),
    ('FINANCE_OFFICER', 'Finance Officer', 'Authorised invoice and payment references'),
    ('AUDITOR', 'Auditor / Read-only', 'Read-only access to records and audit events')
ON CONFLICT (code) DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.code IN (
    'catalog:read', 'catalog:write', 'catalog:manage',
    'location:read', 'location:manage',
    'user:read', 'user:manage', 'role:read', 'audit:read'
)
WHERE r.code = 'SYSTEM_ADMINISTRATOR'
ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.code IN (
    'catalog:read', 'location:read', 'user:read', 'role:read', 'audit:read'
)
WHERE r.code IN ('GENERAL_MANAGER', 'AUDITOR')
ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.code IN ('catalog:read', 'location:read')
WHERE r.code IN (
    'INVENTORY_OFFICER', 'SALES_OFFICER', 'SALES_MANAGER',
    'PROCUREMENT_OFFICER', 'FINANCE_OFFICER'
)
ON CONFLICT DO NOTHING;
