CREATE TABLE invoice_number_sequences (
    invoice_type VARCHAR(255) PRIMARY KEY,
    next_value BIGINT NOT NULL
);

CREATE TABLE invoices (
    id VARCHAR(255) PRIMARY KEY,
    invoice_type VARCHAR(255) NOT NULL,
    status VARCHAR(255) NOT NULL,
    invoice_number VARCHAR(255) NOT NULL UNIQUE,
    point_of_sale VARCHAR(255) NOT NULL,
    cae VARCHAR(255) NOT NULL,
    cae_expires_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    issued_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    currency VARCHAR(255) NOT NULL,
    total_ars NUMERIC(38,2) NOT NULL,
    commission_rate NUMERIC(5,4),
    order_id VARCHAR(255) NOT NULL,
    payment_id VARCHAR(255) NOT NULL,
    sub_order_id VARCHAR(255) NOT NULL,
    seller_id VARCHAR(255) NOT NULL,
    seller_email VARCHAR(255),
    seller_legal_name VARCHAR(255),
    seller_cuit VARCHAR(255),
    buyer_email VARCHAR(255) NOT NULL,
    CONSTRAINT uk_invoice_suborder_type UNIQUE (sub_order_id, invoice_type)
);

CREATE TABLE invoice_lines (
    invoice_id VARCHAR(255) NOT NULL REFERENCES invoices(id),
    description VARCHAR(255) NOT NULL,
    quantity INTEGER NOT NULL,
    unit_price_ars NUMERIC(38,2) NOT NULL,
    subtotal_ars NUMERIC(38,2) NOT NULL,
    position INTEGER NOT NULL
);