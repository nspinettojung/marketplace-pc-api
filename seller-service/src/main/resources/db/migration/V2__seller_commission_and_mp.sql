ALTER TABLE sellers ADD COLUMN commission_rate DECIMAL(5, 4) NULL;
ALTER TABLE sellers ADD COLUMN mp_user_id VARCHAR(128);

CREATE TABLE seller_mp_connections (
    seller_id VARCHAR(255) PRIMARY KEY,
    mp_user_id VARCHAR(128),
    status VARCHAR(255) NOT NULL,
    state VARCHAR(255) NOT NULL UNIQUE,
    created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP(6) WITH TIME ZONE NOT NULL
);
