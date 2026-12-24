CREATE TABLE refunds (
    id VARCHAR(255) PRIMARY KEY,
    payment_id VARCHAR(255) NOT NULL,
    order_id VARCHAR(255) NOT NULL,
    return_id VARCHAR(255) NOT NULL,
    idempotency_key VARCHAR(255) NOT NULL UNIQUE,
    requested_by VARCHAR(255) NOT NULL,
    reason VARCHAR(500) NOT NULL,
    status VARCHAR(255) NOT NULL,
    method VARCHAR(255) NOT NULL,
    amount_ars NUMERIC(38,2) NOT NULL,
    provider_reference VARCHAR(255),
    created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    resolved_at TIMESTAMP(6) WITH TIME ZONE,
    last_error VARCHAR(500)
);

CREATE INDEX idx_refunds_payment_status ON refunds(payment_id, status);
