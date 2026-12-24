ALTER TABLE return_requests
    ADD COLUMN refund_id VARCHAR(255),
    ADD COLUMN refund_amount_ars DECIMAL(19, 2),
    ADD COLUMN refund_requested_by VARCHAR(255),
    ADD COLUMN refund_last_error VARCHAR(500);
