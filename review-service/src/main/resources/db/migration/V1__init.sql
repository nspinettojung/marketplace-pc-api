CREATE TABLE reviews (
    id VARCHAR(255) PRIMARY KEY,
    product_id VARCHAR(255) NOT NULL,
    buyer_email VARCHAR(255) NOT NULL,
    order_id VARCHAR(255) NOT NULL,
    sub_order_id VARCHAR(255) NOT NULL,
    rating INTEGER NOT NULL,
    comment VARCHAR(1000),
    created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    CONSTRAINT uk_reviews_buyer_product UNIQUE (buyer_email, product_id)
);