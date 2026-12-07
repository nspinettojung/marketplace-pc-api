CREATE TABLE pending_invoice_issuances (
    order_id VARCHAR(255) PRIMARY KEY,
    payment_id VARCHAR(255) NOT NULL,
    created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    last_attempt_at TIMESTAMP(6) WITH TIME ZONE,
    attempts INTEGER NOT NULL,
    last_error VARCHAR(500)
);
