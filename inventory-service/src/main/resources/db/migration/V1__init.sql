CREATE TABLE stock_reservations (
    order_id VARCHAR(255) PRIMARY KEY,
    status VARCHAR(255) NOT NULL,
    created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    expires_at TIMESTAMP(6) WITH TIME ZONE NOT NULL
);

CREATE TABLE stock_reservation_items (
    order_id VARCHAR(255) NOT NULL REFERENCES stock_reservations(order_id),
    offer_id VARCHAR(255),
    quantity INTEGER NOT NULL
);