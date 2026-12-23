ALTER TABLE sub_orders ADD COLUMN delivered_at TIMESTAMP(6) WITH TIME ZONE;

CREATE TABLE sub_order_status_history (
    id VARCHAR(255) PRIMARY KEY,
    sub_order_id VARCHAR(255) NOT NULL REFERENCES sub_orders(id),
    status VARCHAR(255) NOT NULL,
    changed_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    note VARCHAR(500)
);

CREATE INDEX idx_sub_order_status_history_sub_order
    ON sub_order_status_history(sub_order_id, changed_at);

CREATE TABLE return_requests (
    id VARCHAR(255) PRIMARY KEY,
    order_id VARCHAR(255) NOT NULL REFERENCES orders(id),
    sub_order_id VARCHAR(255) NOT NULL REFERENCES sub_orders(id),
    buyer_email VARCHAR(255) NOT NULL,
    reason VARCHAR(500) NOT NULL,
    status VARCHAR(255) NOT NULL,
    created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    resolved_at TIMESTAMP(6) WITH TIME ZONE,
    resolution_note VARCHAR(500)
);

CREATE INDEX idx_return_requests_buyer ON return_requests(buyer_email, created_at);
CREATE INDEX idx_return_requests_sub_order ON return_requests(sub_order_id, status);
