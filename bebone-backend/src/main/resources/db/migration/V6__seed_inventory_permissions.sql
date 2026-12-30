INSERT INTO permissions (code, description) VALUES
    ('inventory:read', 'View permitted stock balances, movement history and inventory reports'),
    ('inventory:post', 'Post receipts, issues, transfers, returns and stock counts within assigned warehouses'),
    ('inventory:adjust', 'Approve and post stock adjustments, count variances and reversals'),
    ('inventory:manage', 'Configure warehouse low-stock thresholds and inventory master settings')
ON CONFLICT (code) DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.code IN ('inventory:read', 'inventory:manage')
WHERE r.code = 'SYSTEM_ADMINISTRATOR'
ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.code IN ('inventory:read', 'inventory:adjust')
WHERE r.code = 'GENERAL_MANAGER'
ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.code IN ('inventory:read', 'inventory:post')
WHERE r.code = 'INVENTORY_OFFICER'
ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.code IN ('inventory:read')
WHERE r.code = 'AUDITOR'
ON CONFLICT DO NOTHING;
