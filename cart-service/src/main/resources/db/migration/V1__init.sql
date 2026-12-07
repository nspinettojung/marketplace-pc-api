CREATE TABLE carts (
    id VARCHAR(255) PRIMARY KEY,
    owner_email VARCHAR(255) UNIQUE
);

CREATE TABLE cart_items (
    cart_id VARCHAR(255) NOT NULL REFERENCES carts(id),
    offer_id VARCHAR(255) NOT NULL,
    product_id VARCHAR(255) NOT NULL,
    name VARCHAR(255) NOT NULL,
    seller_id VARCHAR(255) NOT NULL,
    unit_price_ars NUMERIC(38,2) NOT NULL,
    quantity INTEGER NOT NULL
);