CREATE TABLE builds (
    id VARCHAR(255) PRIMARY KEY,
    owner_email VARCHAR(255) NOT NULL,
    name VARCHAR(255) NOT NULL,
    cpu_id VARCHAR(255) NOT NULL,
    motherboard_id VARCHAR(255) NOT NULL,
    gpu_id VARCHAR(255),
    psu_id VARCHAR(255),
    visibility VARCHAR(255) NOT NULL,
    share_token VARCHAR(255) UNIQUE,
    created_at TIMESTAMP(6) WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP(6) WITH TIME ZONE NOT NULL
);

CREATE TABLE build_rams (
    build_id VARCHAR(255) NOT NULL REFERENCES builds(id),
    product_id VARCHAR(255),
    quantity INTEGER NOT NULL,
    position INTEGER NOT NULL
);