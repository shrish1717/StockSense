CREATE DATABASE IF NOT EXISTS stocksense_db;
USE stocksense_db;

CREATE TABLE IF NOT EXISTS products (
    product_id INT AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(100) NOT NULL,
    category VARCHAR(50),
    price DECIMAL(10, 2) NOT NULL,
    current_stock INT NOT NULL DEFAULT 0,
    min_stock INT NOT NULL DEFAULT 10,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS sales (
    sale_id INT AUTO_INCREMENT PRIMARY KEY,
    product_id INT NOT NULL,
    quantity_sold INT NOT NULL,
    sale_date DATE NOT NULL,
    total_amount DECIMAL(10, 2),
    FOREIGN KEY (product_id) REFERENCES products(product_id)
);

CREATE TABLE IF NOT EXISTS stock_movements (
    movement_id INT AUTO_INCREMENT PRIMARY KEY,
    product_id INT NOT NULL,
    movement_type ENUM('IN', 'OUT') NOT NULL,
    quantity INT NOT NULL,
    movement_date DATETIME DEFAULT CURRENT_TIMESTAMP,
    note VARCHAR(255),
    FOREIGN KEY (product_id) REFERENCES products(product_id)
);

CREATE TABLE IF NOT EXISTS suppliers (
    supplier_id INT AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(100) NOT NULL,
    contact VARCHAR(50),
    lead_time_days INT NOT NULL DEFAULT 3
);

CREATE TABLE IF NOT EXISTS alerts (
    id INT AUTO_INCREMENT PRIMARY KEY,
    product_id INT NOT NULL,
    type VARCHAR(50) NOT NULL,
    message VARCHAR(255) NOT NULL,
    created_at TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
    FOREIGN KEY (product_id) REFERENCES products(product_id)
);
INSERT INTO products (name, category, price, current_stock, min_stock) VALUES
('Wireless Mouse', 'Electronics', 599.00, 25, 10),
('Notebook A5', 'Stationery', 120.00, 6, 15),
('Water Bottle 1L', 'Accessories', 299.00, 40, 12);

INSERT INTO sales (product_id, quantity_sold, sale_date, total_amount) VALUES
(1, 3, '2026-11-25', 1797.00),
(1, 5, '2026-11-27', 2995.00),
(2, 8, '2026-11-28', 960.00);

INSERT INTO stock_movements (product_id, movement_type, quantity, note) VALUES
(1, 'IN', 30, 'Initial purchase'),
(1, 'OUT', 5, 'Customer sales'),
(2, 'IN', 14, 'Initial purchase');

INSERT INTO suppliers (name, contact, lead_time_days) VALUES
('Local Wholesale Distributor', '9876543210', 3),
('Metro Direct Supplies', '9876501234', 2);
