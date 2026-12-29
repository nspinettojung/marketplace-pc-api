INSERT INTO products (id, name, category) VALUES ('cpu-881', 'Ryzen 7 9800X3D', 'CPU');
INSERT INTO products (id, name, category) VALUES ('cpu-882', 'Ryzen 5 7600', 'CPU');
INSERT INTO products (id, name, category) VALUES ('cpu-883', 'Core i9 14900K', 'CPU');
INSERT INTO products (id, name, category) VALUES ('mobo-342', 'ASUS B650-PLUS', 'MOTHERBOARD');
INSERT INTO products (id, name, category) VALUES ('mobo-343', 'ASUS Z790-A', 'MOTHERBOARD');
INSERT INTO products (id, name, category) VALUES ('mobo-344', 'ASUS B650M', 'MOTHERBOARD');
INSERT INTO products (id, name, category) VALUES ('mobo-345', 'ASUS B650E', 'MOTHERBOARD');
INSERT INTO products (id, name, category) VALUES ('mobo-346', 'ASUS A620M', 'MOTHERBOARD');
INSERT INTO products (id, name, category) VALUES ('gpu-201', 'RTX 5070', 'GPU');
INSERT INTO products (id, name, category) VALUES ('gpu-202', 'RTX 5080', 'GPU');
INSERT INTO products (id, name, category) VALUES ('psu-501', 'Fuente 650W 80+ Gold', 'PSU');
INSERT INTO products (id, name, category) VALUES ('psu-502', 'Fuente 450W 80+ Bronze', 'PSU');
INSERT INTO products (id, name, category) VALUES ('ram-301', 'Kingston Fury DDR5 32GB', 'RAM');
INSERT INTO products (id, name, category) VALUES ('ram-302', 'Corsair Vengeance DDR4 16GB', 'RAM');
INSERT INTO products (id, name, category) VALUES ('ram-303', 'Corsair Vengeance DDR5 16GB', 'RAM');
INSERT INTO products (id, name, category) VALUES ('ram-304', 'Kingston Fury DDR5 128GB', 'RAM');

INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('cpu-881', 'socket', 'AM5');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('cpu-881', 'series', 'Ryzen 9000');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('cpu-881', 'tdp_w', '120');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('cpu-881', 'memory_type', 'DDR5');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('cpu-881', 'brand', 'AMD');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('cpu-882', 'socket', 'AM5');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('cpu-882', 'series', 'Ryzen 7000');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('cpu-882', 'tdp_w', '65');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('cpu-882', 'memory_type', 'DDR5');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('cpu-882', 'brand', 'AMD');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('cpu-883', 'socket', 'LGA1700');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('cpu-883', 'series', 'Core 14000');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('cpu-883', 'tdp_w', '253');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('cpu-883', 'memory_type', 'DDR5');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('cpu-883', 'brand', 'Intel');

INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('mobo-342', 'socket', 'AM5');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('mobo-342', 'supported_cpu_series', 'Ryzen 7000,Ryzen 9000');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('mobo-342', 'bios_supports_series', 'Ryzen 7000,Ryzen 9000');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('mobo-342', 'memory_type', 'DDR5');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('mobo-342', 'memory_slots', '4');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('mobo-342', 'max_memory_gb', '128');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('mobo-342', 'max_memory_speed_mhz', '6400');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('mobo-342', 'form_factor', 'ATX');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('mobo-342', 'chipset', 'B650');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('mobo-342', 'brand', 'ASUS');

INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('mobo-343', 'socket', 'LGA1700');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('mobo-343', 'supported_cpu_series', 'Core 14000');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('mobo-343', 'bios_supports_series', 'Core 14000');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('mobo-343', 'memory_type', 'DDR5');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('mobo-343', 'memory_slots', '4');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('mobo-343', 'max_memory_gb', '192');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('mobo-343', 'max_memory_speed_mhz', '7200');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('mobo-343', 'form_factor', 'ATX');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('mobo-343', 'chipset', 'Z790');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('mobo-343', 'brand', 'ASUS');

INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('mobo-344', 'socket', 'AM5');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('mobo-344', 'supported_cpu_series', 'Ryzen 7000');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('mobo-344', 'bios_supports_series', 'Ryzen 7000,Ryzen 9000');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('mobo-344', 'memory_type', 'DDR5');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('mobo-344', 'memory_slots', '4');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('mobo-344', 'max_memory_gb', '128');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('mobo-344', 'max_memory_speed_mhz', '6000');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('mobo-344', 'form_factor', 'mATX');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('mobo-344', 'chipset', 'B650M');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('mobo-344', 'brand', 'ASUS');

INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('mobo-345', 'socket', 'AM5');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('mobo-345', 'supported_cpu_series', 'Ryzen 7000,Ryzen 9000');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('mobo-345', 'bios_supports_series', 'Ryzen 7000');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('mobo-345', 'memory_type', 'DDR5');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('mobo-345', 'memory_slots', '4');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('mobo-345', 'max_memory_gb', '128');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('mobo-345', 'max_memory_speed_mhz', '6400');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('mobo-345', 'form_factor', 'ATX');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('mobo-345', 'chipset', 'B650E');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('mobo-345', 'brand', 'ASUS');

INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('mobo-346', 'socket', 'AM5');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('mobo-346', 'supported_cpu_series', 'Ryzen 7000,Ryzen 9000');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('mobo-346', 'bios_supports_series', 'Ryzen 7000,Ryzen 9000');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('mobo-346', 'memory_type', 'DDR5');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('mobo-346', 'memory_slots', '4');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('mobo-346', 'max_memory_gb', '64');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('mobo-346', 'max_memory_speed_mhz', '5200');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('mobo-346', 'form_factor', 'mATX');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('mobo-346', 'chipset', 'A620M');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('mobo-346', 'brand', 'ASUS');

INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('gpu-201', 'memory_type', 'GDDR7');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('gpu-201', 'form_factor', 'ATX');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('gpu-201', 'tdp_w', '250');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('gpu-201', 'brand', 'NVIDIA');

INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('gpu-202', 'memory_type', 'GDDR7');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('gpu-202', 'form_factor', 'ATX');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('gpu-202', 'tdp_w', '320');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('gpu-202', 'brand', 'NVIDIA');

INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('psu-501', 'wattage', '650');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('psu-501', 'efficiency', '80+ Gold');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('psu-501', 'brand', 'Corsair');

INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('psu-502', 'wattage', '450');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('psu-502', 'efficiency', '80+ Bronze');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('psu-502', 'brand', 'Thermaltake');

INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('ram-301', 'memory_type', 'DDR5');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('ram-301', 'modules', '2');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('ram-301', 'capacity_gb', '32');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('ram-301', 'speed_mhz', '6000');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('ram-301', 'brand', 'Kingston');

INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('ram-302', 'memory_type', 'DDR4');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('ram-302', 'modules', '2');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('ram-302', 'capacity_gb', '16');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('ram-302', 'speed_mhz', '3200');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('ram-302', 'brand', 'Corsair');

INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('ram-303', 'memory_type', 'DDR5');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('ram-303', 'modules', '1');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('ram-303', 'capacity_gb', '16');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('ram-303', 'speed_mhz', '6000');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('ram-303', 'brand', 'Corsair');

INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('ram-304', 'memory_type', 'DDR5');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('ram-304', 'modules', '2');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('ram-304', 'capacity_gb', '128');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('ram-304', 'speed_mhz', '5600');
INSERT INTO product_specifications (product_id, attribute_name, attribute_value) VALUES ('ram-304', 'brand', 'Kingston');

INSERT INTO product_offers (product_id, id, seller_id, published, active, price_ars, stock) VALUES ('cpu-881', 'offer-1', 'seller-1', TRUE, TRUE, 489990, 3);
INSERT INTO product_offers (product_id, id, seller_id, published, active, price_ars, stock) VALUES ('cpu-882', 'offer-2', 'seller-1', TRUE, TRUE, 350000, 4);
INSERT INTO product_offers (product_id, id, seller_id, published, active, price_ars, stock) VALUES ('cpu-883', 'offer-3', 'seller-1', TRUE, FALSE, 200000, 2);
INSERT INTO product_offers (product_id, id, seller_id, published, active, price_ars, stock) VALUES ('gpu-201', 'offer-4', 'seller-1', TRUE, TRUE, 899990, 2);
INSERT INTO product_offers (product_id, id, seller_id, published, active, price_ars, stock) VALUES ('ram-301', 'offer-5', 'seller-1', TRUE, TRUE, 120000, 5);
INSERT INTO product_offers (product_id, id, seller_id, published, active, price_ars, stock) VALUES ('mobo-342', 'offer-6', 'seller-1', TRUE, TRUE, 250000, 3);
INSERT INTO product_offers (product_id, id, seller_id, published, active, price_ars, stock) VALUES ('mobo-343', 'offer-7', 'seller-1', TRUE, TRUE, 300000, 2);
INSERT INTO product_offers (product_id, id, seller_id, published, active, price_ars, stock) VALUES ('mobo-344', 'offer-8', 'seller-1', TRUE, TRUE, 180000, 4);
INSERT INTO product_offers (product_id, id, seller_id, published, active, price_ars, stock) VALUES ('mobo-345', 'offer-9', 'seller-1', TRUE, TRUE, 280000, 2);
INSERT INTO product_offers (product_id, id, seller_id, published, active, price_ars, stock) VALUES ('mobo-346', 'offer-10', 'seller-1', TRUE, TRUE, 150000, 3);
INSERT INTO product_offers (product_id, id, seller_id, published, active, price_ars, stock) VALUES ('ram-302', 'offer-11', 'seller-1', TRUE, TRUE, 90000, 5);
INSERT INTO product_offers (product_id, id, seller_id, published, active, price_ars, stock) VALUES ('ram-303', 'offer-12', 'seller-1', TRUE, TRUE, 110000, 6);
INSERT INTO product_offers (product_id, id, seller_id, published, active, price_ars, stock) VALUES ('ram-304', 'offer-13', 'seller-1', TRUE, TRUE, 450000, 2);
INSERT INTO product_offers (product_id, id, seller_id, published, active, price_ars, stock) VALUES ('gpu-202', 'offer-14', 'seller-2', TRUE, TRUE, 1500000, 1);
INSERT INTO product_offers (product_id, id, seller_id, published, active, price_ars, stock) VALUES ('psu-501', 'offer-15', 'seller-1', TRUE, TRUE, 180000, 3);
INSERT INTO product_offers (product_id, id, seller_id, published, active, price_ars, stock) VALUES ('psu-502', 'offer-16', 'seller-1', TRUE, TRUE, 110000, 4);

UPDATE products SET created_at = CURRENT_TIMESTAMP;
UPDATE products SET min_price_ars = (SELECT MIN(o.price_ars) FROM product_offers o WHERE o.product_id = products.id AND o.published = TRUE AND o.active = TRUE AND o.stock > 0 AND o.price_ars IS NOT NULL);
