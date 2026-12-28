CREATE TABLE payment_split_lines (
    id VARCHAR(255) PRIMARY KEY,
    payment_id VARCHAR(255) NOT NULL,
    sub_order_id VARCHAR(255) NOT NULL,
    seller_id VARCHAR(255) NOT NULL,
    category VARCHAR(255) NOT NULL,
    commission_source VARCHAR(255) NOT NULL,
    subtotal_ars DECIMAL(18, 2) NOT NULL,
    commission_rate DECIMAL(5, 4) NOT NULL,
    commission_ars DECIMAL(18, 2) NOT NULL,
    seller_amount_ars DECIMAL(18, 2) NOT NULL,
    mp_user_id VARCHAR(128),
    split_applied BOOLEAN NOT NULL,
    reason VARCHAR(255) NOT NULL
);

CREATE INDEX idx_payment_split_lines_payment_id ON payment_split_lines (payment_id);
