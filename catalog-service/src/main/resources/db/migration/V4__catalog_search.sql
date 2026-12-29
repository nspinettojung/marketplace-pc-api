ALTER TABLE products ADD COLUMN min_price_ars NUMERIC(38,2);
ALTER TABLE products ADD COLUMN created_at TIMESTAMP(6) WITH TIME ZONE;

UPDATE products p SET min_price_ars = (
    SELECT MIN(o.price_ars) FROM product_offers o
    WHERE o.product_id = p.id
      AND o.published = TRUE
      AND o.active = TRUE
      AND o.stock > 0
      AND o.price_ars IS NOT NULL
);
UPDATE products SET created_at = CURRENT_TIMESTAMP;

CREATE INDEX idx_products_min_price ON products(min_price_ars);
CREATE INDEX idx_products_category_created ON products(category, created_at DESC);
CREATE INDEX idx_products_name_lower ON products(lower(name));
CREATE INDEX idx_product_specifications_filter ON product_specifications(attribute_name, attribute_value);
CREATE INDEX idx_product_offers_product ON product_offers(product_id);
