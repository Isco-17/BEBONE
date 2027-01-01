CREATE TABLE report_export_jobs (
    id BIGSERIAL PRIMARY KEY,
    report_name VARCHAR(120) NOT NULL,
    format VARCHAR(10) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'COMPLETED',
    requested_by BIGINT NOT NULL REFERENCES users(id),
    requested_at TIMESTAMPTZ NOT NULL DEFAULT CURRENT_TIMESTAMP,
    completed_at TIMESTAMPTZ,
    expires_at TIMESTAMPTZ,
    filters_json TEXT,
    file_name VARCHAR(255),
    content_type VARCHAR(120),
    file_bytes BYTEA,
    row_count INTEGER,
    error_message VARCHAR(1000)
);

CREATE INDEX idx_report_export_jobs_requested_by ON report_export_jobs(requested_by, requested_at DESC);
CREATE INDEX idx_report_export_jobs_report ON report_export_jobs(report_name, requested_at DESC);
