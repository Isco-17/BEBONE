CREATE TABLE IF NOT EXISTS domain_events (
    id              BIGSERIAL PRIMARY KEY,
    event_type      VARCHAR(120) NOT NULL,
    entity_type     VARCHAR(80)  NOT NULL,
    entity_id       VARCHAR(120),
    warehouse_id    BIGINT,
    actor_id        BIGINT,
    actor_username  VARCHAR(120),
    summary         VARCHAR(500),
    details_json    JSONB,
    occurred_at     TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);
CREATE INDEX IF NOT EXISTS idx_domain_events_occurred ON domain_events (occurred_at DESC, id DESC);
CREATE INDEX IF NOT EXISTS idx_domain_events_warehouse ON domain_events (warehouse_id, occurred_at DESC);
CREATE INDEX IF NOT EXISTS idx_domain_events_type ON domain_events (event_type, occurred_at DESC);

ALTER TABLE report_export_jobs
    ALTER COLUMN status TYPE VARCHAR(20);

ALTER TABLE report_export_jobs
    ADD COLUMN IF NOT EXISTS started_at TIMESTAMPTZ;

UPDATE report_export_jobs SET status = 'COMPLETED' WHERE status IS NULL;
