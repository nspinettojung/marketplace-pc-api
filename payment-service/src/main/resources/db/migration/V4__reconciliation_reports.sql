CREATE TABLE reconciliation_reports (
    id VARCHAR(255) PRIMARY KEY,
    report_date DATE NOT NULL UNIQUE,
    local_total_ars NUMERIC(38,2) NOT NULL,
    provider_total_ars NUMERIC(38,2),
    difference_ars NUMERIC(38,2),
    status VARCHAR(255) NOT NULL,
    local_movements INTEGER NOT NULL,
    provider_movements INTEGER NOT NULL,
    missing_in_provider INTEGER NOT NULL,
    missing_in_local INTEGER NOT NULL,
    attempts INTEGER NOT NULL,
    last_error VARCHAR(500),
    generated_at TIMESTAMP(6) WITH TIME ZONE NOT NULL
);
