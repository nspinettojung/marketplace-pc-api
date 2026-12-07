CREATE TABLE stock_decrements (
    id VARCHAR(255) PRIMARY KEY,
    operation_id VARCHAR(255) NOT NULL,
    offer_id VARCHAR(255) NOT NULL,
    quantity INTEGER NOT NULL,
    applied_at TIMESTAMP(6) WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_stock_decrements_operation ON stock_decrements(operation_id);
