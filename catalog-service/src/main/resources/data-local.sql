INSERT INTO products (id, name, category) VALUES ('cpu-881', 'Ryzen 7 9800X3D', 'CPU');
INSERT INTO products (id, name, category) VALUES ('cpu-882', 'Ryzen 5 7600', 'CPU');
INSERT INTO products (id, name, category) VALUES ('cpu-883', 'Core i9 14900K', 'CPU');
INSERT INTO products (id, name, category) VALUES ('gpu-201', 'RTX 5070', 'GPU');
INSERT INTO products (id, name, category) VALUES ('ram-301', 'Kingston Fury DDR5 32GB', 'RAM');

INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('cpu-881', 'socket', 'AM5');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('cpu-881', 'memory_type', 'DDR5');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('cpu-881', 'brand', 'AMD');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('cpu-882', 'socket', 'AM5');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('cpu-882', 'memory_type', 'DDR5');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('cpu-882', 'brand', 'AMD');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('cpu-883', 'socket', 'LGA1700');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('cpu-883', 'memory_type', 'DDR5');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('cpu-883', 'brand', 'Intel');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('gpu-201', 'memory_type', 'GDDR7');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('gpu-201', 'form_factor', 'ATX');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('gpu-201', 'brand', 'NVIDIA');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('ram-301', 'memory_type', 'DDR5');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('ram-301', 'brand', 'Kingston');

INSERT INTO product_offers (product_id, id, seller_id, published, active, price_ars, stock) VALUES ('cpu-881', 'offer-1', 'seller-1', TRUE, TRUE, 489990, 3);
INSERT INTO product_offers (product_id, id, seller_id, published, active, price_ars, stock) VALUES ('cpu-882', 'offer-2', 'seller-1', TRUE, TRUE, 350000, 4);
INSERT INTO product_offers (product_id, id, seller_id, published, active, price_ars, stock) VALUES ('cpu-883', 'offer-3', 'seller-1', TRUE, FALSE, 200000, 2);
INSERT INTO product_offers (product_id, id, seller_id, published, active, price_ars, stock) VALUES ('gpu-201', 'offer-4', 'seller-1', TRUE, TRUE, 899990, 2);
INSERT INTO product_offers (product_id, id, seller_id, published, active, price_ars, stock) VALUES ('ram-301', 'offer-5', 'seller-1', TRUE, TRUE, 120000, 5);
