INSERT INTO permissions (code, description) VALUES
    ('role:manage', 'Create custom roles and maintain role permission matrices')
ON CONFLICT (code) DO NOTHING;

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id
FROM roles r
JOIN permissions p ON p.code = 'role:manage'
WHERE r.code = 'SYSTEM_ADMINISTRATOR'
ON CONFLICT DO NOTHING;

ALTER TABLE units_of_measure ADD COLUMN active BOOLEAN NOT NULL DEFAULT TRUE;

ALTER TABLE users
    ADD COLUMN mfa_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    ADD COLUMN mfa_secret VARCHAR(64),
    ADD COLUMN mfa_pending_secret VARCHAR(64);

CREATE TABLE password_reset_tokens (
    id BIGSERIAL PRIMARY KEY,
    user_id BIGINT NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    token_hash VARCHAR(64) NOT NULL UNIQUE,
    expires_at TIMESTAMPTZ NOT NULL,
    used_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP
);
CREATE INDEX idx_password_reset_tokens_user ON password_reset_tokens (user_id);

ALTER TABLE audit_events
    ADD COLUMN prev_hash VARCHAR(64),
    ADD COLUMN entry_hash VARCHAR(64);

CREATE TABLE audit_chain_head (
    id BOOLEAN PRIMARY KEY DEFAULT TRUE CHECK (id),
    last_hash VARCHAR(64) NOT NULL DEFAULT ''
);
INSERT INTO audit_chain_head (id, last_hash) VALUES (TRUE, '');

CREATE OR REPLACE FUNCTION bebone_prevent_audit_event_mutation() RETURNS trigger AS $$
BEGIN
    RAISE EXCEPTION 'audit_events is append-only and tamper-evident';
END;
$$ LANGUAGE plpgsql;

CREATE TRIGGER trg_audit_events_immutable
    BEFORE UPDATE OR DELETE ON audit_events
    FOR EACH ROW EXECUTE FUNCTION bebone_prevent_audit_event_mutation();
