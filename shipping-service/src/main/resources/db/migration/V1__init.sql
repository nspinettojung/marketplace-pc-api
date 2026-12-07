CREATE TABLE shipments (
    id VARCHAR(255) PRIMARY KEY,
    sub_order_id VARCHAR(255) NOT NULL UNIQUE,
    order_id VARCHAR(255) NOT NULL,
    seller_id VARCHAR(255) NOT NULL,
    seller_email VARCHAR(255) NOT NULL,
    seller_name VARCHAR(255),
    buyer_email VARCHAR(255) NOT NULL,
    tracking_number VARCHAR(255) NOT NULL UNIQUE,
    carrier VARCHAR(255) NOT NULL,
    delivery_type VARCHAR(255) NOT NULL,
    status VARCHAR(255) NOT NULL,
    price_ars NUMERIC(38,2) NOT NULL,
    estimated_days INTEGER NOT NULL,
    recipient_name VARCHAR(255) NOT NULL,
    postal_code VARCHAR(255),
    street VARCHAR(255),
    city VARCHAR(255),
    province VARCHAR(255),
    weight_grams INTEGER,
    length_cm INTEGER,
    width_cm INTEGER,
    height_cm INTEGER,
    pickup_address VARCHAR(255),
    created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP(6) WITH TIME ZONE NOT NULL
);

CREATE TABLE shipment_events (
    shipment_id VARCHAR(255) NOT NULL REFERENCES shipments(id),
    status VARCHAR(255),
    description VARCHAR(255),
    occurred_at TIMESTAMP(6) WITH TIME ZONE,
    position INTEGER NOT NULL
);

CREATE TABLE processed_webhook_events (
    event_id VARCHAR(255) PRIMARY KEY,
    shipment_id VARCHAR(255) NOT NULL,
    processed_at TIMESTAMP(6) WITH TIME ZONE NOT NULL
);