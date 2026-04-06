CREATE TABLE IF NOT EXISTS products (
    product_id BIGINT,
    product_sku BIGINT,
    product_name VARCHAR(255),
    product_amount BIGINT,
    product_data TEXT,
    loyality_data TEXT
);

CREATE TABLE IF NOT EXISTS loyality_data (
    product_sku BIGINT PRIMARY KEY,
    loyality_data TEXT
);
