CREATE TABLE payments (
    id VARCHAR(255) PRIMARY KEY,
    order_id VARCHAR(255) NOT NULL,
    buyer_email VARCHAR(255) NOT NULL,
    method VARCHAR(255) NOT NULL,
    status VARCHAR(255) NOT NULL,
    amount_ars NUMERIC(38,2) NOT NULL,
    created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    expires_at TIMESTAMP(6) WITH TIME ZONE,
    provider_reference VARCHAR(255),
    init_point VARCHAR(255),
    transfer_alias VARCHAR(255),
    transfer_cbu VARCHAR(255),
    transfer_holder VARCHAR(255)
);

CREATE TABLE webhook_events (
    id VARCHAR(255) PRIMARY KEY,
    received_at TIMESTAMP(6) WITH TIME ZONE NOT NULL
);