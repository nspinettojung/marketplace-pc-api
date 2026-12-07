CREATE TABLE products (
    id VARCHAR(255) PRIMARY KEY,
    name VARCHAR(255),
    category VARCHAR(255)
);

CREATE TABLE product_specifications (
    product_id VARCHAR(255) NOT NULL REFERENCES products(id),
    attribute_name VARCHAR(255) NOT NULL,
    attribute_value VARCHAR(255),
    PRIMARY KEY (product_id, attribute_name)
);

CREATE TABLE product_offers (
    product_id VARCHAR(255) NOT NULL REFERENCES products(id),
    id VARCHAR(255),
    seller_id VARCHAR(255),
    published BOOLEAN,
    active BOOLEAN,
    price_ars NUMERIC(38,2),
    stock INTEGER NOT NULL
);