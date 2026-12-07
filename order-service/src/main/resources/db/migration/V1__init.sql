CREATE TABLE orders (
    id VARCHAR(255) PRIMARY KEY,
    buyer_email VARCHAR(255) NOT NULL,
    created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    total_ars NUMERIC(38,2) NOT NULL,
    status VARCHAR(255) NOT NULL
);

CREATE TABLE sub_orders (
    id VARCHAR(255) PRIMARY KEY,
    seller_id VARCHAR(255) NOT NULL,
    status VARCHAR(255) NOT NULL,
    subtotal_ars NUMERIC(38,2) NOT NULL,
    order_id VARCHAR(255) NOT NULL REFERENCES orders(id)
);

CREATE TABLE sub_order_items (
    sub_order_id VARCHAR(255) NOT NULL REFERENCES sub_orders(id),
    offer_id VARCHAR(255) NOT NULL,
    product_id VARCHAR(255) NOT NULL,
    name VARCHAR(255) NOT NULL,
    unit_price_ars NUMERIC(38,2) NOT NULL,
    quantity INTEGER NOT NULL,
    subtotal NUMERIC(38,2) NOT NULL
);

CREATE TABLE checkout_idempotency (
    id VARCHAR(255) PRIMARY KEY,
    buyer_email VARCHAR(255) NOT NULL,
    idempotency_key VARCHAR(255) NOT NULL,
    order_id VARCHAR(255) NOT NULL,
    created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    CONSTRAINT uk_checkout_buyer_key UNIQUE (buyer_email, idempotency_key)
);