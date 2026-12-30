INSERT INTO permissions (code, description) VALUES
    ('supplier:read', 'View suppliers and supplier master data'),
    ('supplier:manage', 'Create and update suppliers'),
    ('procurement:read', 'View requisitions, purchase orders, goods receipts and procurement reports'),
    ('procurement:request', 'Create and submit purchase requisitions'),
    ('procurement:approve', 'Approve, reject or return requisitions and purchase orders'),
    ('procurement:manage', 'Create, update, issue, amend and cancel purchase orders'),
    ('procurement:receive', 'Create and post goods receipts')
ON CONFLICT (code) DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.code IN (
    'supplier:read','supplier:manage','procurement:read','procurement:request','procurement:approve','procurement:manage','procurement:receive'
)
WHERE r.code = 'SYSTEM_ADMINISTRATOR'
ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.code IN ('supplier:read','procurement:read','procurement:approve')
WHERE r.code = 'GENERAL_MANAGER'
ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.code IN ('supplier:read','supplier:manage','procurement:read','procurement:request','procurement:manage')
WHERE r.code = 'PROCUREMENT_OFFICER'
ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.code IN ('procurement:read','procurement:receive','inventory:read','inventory:post')
WHERE r.code = 'INVENTORY_OFFICER'
ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.code IN ('supplier:read','procurement:read')
WHERE r.code = 'FINANCE_OFFICER'
ON CONFLICT DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.code IN ('supplier:read','procurement:read')
WHERE r.code = 'AUDITOR'
ON CONFLICT DO NOTHING;
