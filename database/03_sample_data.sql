-- ============================================================================
-- Sample data for demonstration and testing.
-- Requires 01_schema.sql and 02_reference_data.sql.
--
-- Dates are relative to CURDATE(), so the demo always shows current bookings.
-- Money values are chosen so every invoice reconciles exactly (see comments).
--
-- Users are created with password_hash = 'NEEDS_HASH'. The application's
-- first-run seeder (Phase 8) replaces these with BCrypt hashes of the demo
-- passwords listed in database/README.md. Do not use these accounts in production.
-- ============================================================================

USE hotel_management;

-- ---------------------------------------------------------------------------
-- Users (one per role) and matching employees
-- ---------------------------------------------------------------------------
INSERT INTO users (username, password_hash, full_name, email, role_id)
SELECT 'admin', 'NEEDS_HASH', 'System Administrator', 'admin@samplehotel.local', id FROM roles WHERE code = 'ADMIN'
UNION ALL
SELECT 'manager', 'NEEDS_HASH', 'Nadia Karim', 'manager@samplehotel.local', id FROM roles WHERE code = 'MANAGER'
UNION ALL
SELECT 'reception', 'NEEDS_HASH', 'Rahim Uddin', 'reception@samplehotel.local', id FROM roles WHERE code = 'RECEPTIONIST'
UNION ALL
SELECT 'accounts', 'NEEDS_HASH', 'Sadia Islam', 'accounts@samplehotel.local', id FROM roles WHERE code = 'ACCOUNTANT'
UNION ALL
SELECT 'housekeeping', 'NEEDS_HASH', 'Kamal Hossain', 'housekeeping@samplehotel.local', id FROM roles WHERE code = 'HOUSEKEEPING'
UNION ALL
SELECT 'restaurant', 'NEEDS_HASH', 'Tanvir Ahmed', 'restaurant@samplehotel.local', id FROM roles WHERE code = 'RESTAURANT';

INSERT INTO employees (user_id, department_id, full_name, phone, designation, monthly_salary, joined_on, status)
SELECT u.id, d.id, u.full_name, '01700000001', 'General Manager', 95000.00, '2021-03-01', 'ACTIVE'
  FROM users u JOIN departments d ON d.name = 'Management' WHERE u.username = 'manager'
UNION ALL
SELECT u.id, d.id, u.full_name, '01700000002', 'Front Desk Officer', 32000.00, '2022-06-15', 'ACTIVE'
  FROM users u JOIN departments d ON d.name = 'Front Office' WHERE u.username = 'reception'
UNION ALL
SELECT u.id, d.id, u.full_name, '01700000003', 'Senior Accountant', 55000.00, '2020-11-01', 'ACTIVE'
  FROM users u JOIN departments d ON d.name = 'Accounts' WHERE u.username = 'accounts'
UNION ALL
SELECT u.id, d.id, u.full_name, '01700000004', 'Housekeeping Supervisor', 28000.00, '2023-01-10', 'ACTIVE'
  FROM users u JOIN departments d ON d.name = 'Housekeeping' WHERE u.username = 'housekeeping'
UNION ALL
SELECT u.id, d.id, u.full_name, '01700000005', 'Restaurant Captain', 30000.00, '2022-09-01', 'ACTIVE'
  FROM users u JOIN departments d ON d.name = 'Food and Beverage' WHERE u.username = 'restaurant';

-- Two housekeeping staff without login accounts (cleaners)
INSERT INTO employees (user_id, department_id, full_name, phone, designation, monthly_salary, joined_on, status)
SELECT NULL, d.id, 'Jahanara Begum', '01700000006', 'Room Attendant', 18000.00, '2024-02-01', 'ACTIVE'
  FROM departments d WHERE d.name = 'Housekeeping'
UNION ALL
SELECT NULL, d.id, 'Shahin Mia', '01700000007', 'Room Attendant', 18000.00, '2024-05-20', 'ACTIVE'
  FROM departments d WHERE d.name = 'Housekeeping';

-- ---------------------------------------------------------------------------
-- Rooms: 32 rooms over four floors
--   Floor 1: 101-110 Standard
--   Floor 2: 201-205 Deluxe, 206-210 Super Deluxe
--   Floor 3: 301-305 Executive, 306-310 Suite
--   Floor 4: 401-402 Presidential Suite
-- ---------------------------------------------------------------------------
INSERT INTO rooms (room_number, floor, room_type_id, capacity, bed_configuration, price_per_night, status, description)
WITH RECURSIVE seq AS (
    SELECT 1 AS n
    UNION ALL
    SELECT n + 1 FROM seq WHERE n < 32
),
numbered AS (
    SELECT n,
           CASE
               WHEN n <= 10 THEN 100 + n
               WHEN n <= 20 THEN 200 + (n - 10)
               WHEN n <= 30 THEN 300 + (n - 20)
               ELSE 400 + (n - 30)
           END AS room_no
    FROM seq
),
typed AS (
    SELECT room_no,
           FLOOR(room_no / 100) AS floor_no,
           CASE
               WHEN room_no < 200 THEN 'STANDARD'
               WHEN room_no < 206 THEN 'DELUXE'
               WHEN room_no < 210 THEN 'SUPER_DELUXE'
               WHEN room_no < 301 THEN 'SUPER_DELUXE'
               WHEN room_no < 306 THEN 'EXECUTIVE'
               WHEN room_no < 311 THEN 'SUITE'
               ELSE 'PRESIDENTIAL_SUITE'
           END AS type_code
    FROM numbered
)
SELECT CAST(t.room_no AS CHAR), t.floor_no, rt.id, rt.default_capacity,
       CASE rt.code WHEN 'STANDARD' THEN 'Queen' WHEN 'DELUXE' THEN 'Queen'
                    WHEN 'SUPER_DELUXE' THEN 'King' WHEN 'EXECUTIVE' THEN 'King'
                    WHEN 'SUITE' THEN 'King + Sofa bed' ELSE 'King + Living room' END,
       rt.default_price, 'AVAILABLE', CONCAT(rt.name, ' room, floor ', t.floor_no)
FROM typed t JOIN room_types rt ON rt.code = t.type_code
ORDER BY t.room_no;

-- Amenities: every room gets the basics; higher categories get more.
INSERT INTO room_amenity_map (room_id, amenity_id)
SELECT r.id, a.id FROM rooms r
JOIN room_amenities a ON a.name IN ('Air conditioning', 'Wi-Fi', 'Flat-screen TV')
UNION
SELECT r.id, a.id FROM rooms r
JOIN room_types rt ON rt.id = r.room_type_id AND rt.code <> 'STANDARD'
JOIN room_amenities a ON a.name IN ('Mini bar', 'Safe', 'Work desk')
UNION
SELECT r.id, a.id FROM rooms r
JOIN room_types rt ON rt.id = r.room_type_id AND rt.code IN ('SUITE', 'PRESIDENTIAL_SUITE')
JOIN room_amenities a ON a.name IN ('Bathtub', 'Balcony', 'Coffee machine');

-- ---------------------------------------------------------------------------
-- Guests
-- ---------------------------------------------------------------------------
INSERT INTO guests (full_name, phone, email, address, nationality, id_type, id_number) VALUES
 ('Arif Hossain',   '01811000001', 'arif.hossain@example.com', 'Dhanmondi, Dhaka',       'Bangladeshi', 'NID',      '1990123456789'),
 ('Sara Ahmed',     '01811000002', 'sara.ahmed@example.com',   'Agrabad, Chattogram',    'Bangladeshi', 'PASSPORT', 'BD1234567'),
 ('John Smith',     '+1-555-0100', 'john.smith@example.com',   '12 Oak Street, Boston',  'American',    'PASSPORT', 'US987654321'),
 ('Priya Sharma',   '+91-98100-00003', 'priya.sharma@example.com', 'Connaught Place, Delhi', 'Indian',   'PASSPORT', 'IN556677889'),
 ('Mehedi Hasan',   '01811000005', 'mehedi.hasan@example.com', 'Zindabazar, Sylhet',     'Bangladeshi', 'NID',      '1985098765432'),
 ('Lena Muller',    '+49-30-5550006', 'lena.muller@example.com', 'Friedrichstrasse 10, Berlin', 'German', 'PASSPORT', 'DE778899001'),
 ('Nadia Karim',    '01811000007', NULL,                       'Khulna Sadar',           'Bangladeshi', NULL,       NULL),
 ('David Chen',     '+65-6555-0008', 'david.chen@example.com', 'Orchard Road, Singapore', 'Singaporean', 'PASSPORT', 'SG33221100');

-- ---------------------------------------------------------------------------
-- Reservations
--   RSV-A  Arif Hossain     Room 101  checked in  (today-2 .. today+1)
--   RSV-B  Sara Ahmed       Room 206  checked in  (today-1 .. today+2)
--   RSV-C  John Smith       Room 301  confirmed   (today+3 .. today+6)
--   RSV-D  Mehedi Hasan     Room 102  checked out (today-5 .. today-2)
--   RSV-E  Lena Muller      Room 103  cancelled   (today+1 .. today+4)
--   RSV-F  David Chen       Room 306  confirmed   (today+5 .. today+7), 10% discount
-- ---------------------------------------------------------------------------
INSERT INTO reservations (confirmation_number, guest_id, check_in_date, check_out_date, status,
                          adults, children, discount_type, discount_value, discount_amount,
                          special_requests, cancellation_reason, created_by)
SELECT 'HMS-20261123-0001', g.id, DATE_SUB(CURDATE(), INTERVAL 2 DAY), DATE_ADD(CURDATE(), INTERVAL 1 DAY),
       'CHECKED_IN', 1, 0, 'NONE', 0, 0, 'Late arrival expected', NULL, u.id
  FROM guests g JOIN users u ON u.username = 'reception' WHERE g.full_name = 'Arif Hossain'
UNION ALL
SELECT 'HMS-20261124-0002', g.id, DATE_SUB(CURDATE(), INTERVAL 1 DAY), DATE_ADD(CURDATE(), INTERVAL 2 DAY),
       'CHECKED_IN', 2, 0, 'NONE', 0, 0, 'Extra pillows', NULL, u.id
  FROM guests g JOIN users u ON u.username = 'reception' WHERE g.full_name = 'Sara Ahmed'
UNION ALL
SELECT 'HMS-20261125-0003', g.id, DATE_ADD(CURDATE(), INTERVAL 3 DAY), DATE_ADD(CURDATE(), INTERVAL 6 DAY),
       'CONFIRMED', 2, 0, 'NONE', 0, 0, NULL, NULL, u.id
  FROM guests g JOIN users u ON u.username = 'reception' WHERE g.full_name = 'John Smith'
UNION ALL
SELECT 'HMS-20261120-0004', g.id, DATE_SUB(CURDATE(), INTERVAL 5 DAY), DATE_SUB(CURDATE(), INTERVAL 2 DAY),
       'CHECKED_OUT', 1, 0, 'NONE', 0, 0, NULL, NULL, u.id
  FROM guests g JOIN users u ON u.username = 'reception' WHERE g.full_name = 'Mehedi Hasan'
UNION ALL
SELECT 'HMS-20261125-0005', g.id, DATE_ADD(CURDATE(), INTERVAL 1 DAY), DATE_ADD(CURDATE(), INTERVAL 4 DAY),
       'CANCELLED', 1, 0, 'NONE', 0, 0, NULL, 'Guest changed travel plans', u.id
  FROM guests g JOIN users u ON u.username = 'reception' WHERE g.full_name = 'Lena Muller'
UNION ALL
SELECT 'HMS-20261125-0006', g.id, DATE_ADD(CURDATE(), INTERVAL 5 DAY), DATE_ADD(CURDATE(), INTERVAL 7 DAY),
       'CONFIRMED', 2, 0, 'PERCENT', 10.00, 0, 'Anniversary, please prepare flowers', NULL, u.id
  FROM guests g JOIN users u ON u.username = 'reception' WHERE g.full_name = 'David Chen';

-- Discount amount resolved from the percent and the room charge (2 nights x 14000 = 28000 for RSV-F)
UPDATE reservations SET discount_amount = 2800.00 WHERE confirmation_number = 'HMS-20261125-0006';

-- Rooms booked per reservation, with nightly rate locked at booking time
INSERT INTO reservation_rooms (reservation_id, room_id, nightly_rate)
SELECT r.id, rm.id, rm.price_per_night FROM reservations r JOIN rooms rm
 WHERE (r.confirmation_number = 'HMS-20261123-0001' AND rm.room_number = '101')
    OR (r.confirmation_number = 'HMS-20261124-0002' AND rm.room_number = '206')
    OR (r.confirmation_number = 'HMS-20261125-0003' AND rm.room_number = '301')
    OR (r.confirmation_number = 'HMS-20261120-0004' AND rm.room_number = '102')
    OR (r.confirmation_number = 'HMS-20261125-0005' AND rm.room_number = '103')
    OR (r.confirmation_number = 'HMS-20261125-0006' AND rm.room_number = '306');

-- Room nights for every reservation that holds rooms (not cancelled).
-- The primary key (room_id, stay_date) is the double-booking backstop.
INSERT INTO room_nights (room_id, stay_date, reservation_id)
WITH RECURSIVE nums AS (
    SELECT 0 AS n
    UNION ALL
    SELECT n + 1 FROM nums WHERE n < 30
)
SELECT rr.room_id, DATE_ADD(r.check_in_date, INTERVAL nums.n DAY), r.id
  FROM reservation_rooms rr
  JOIN reservations r ON r.id = rr.reservation_id
  CROSS JOIN nums
 WHERE r.status IN ('PENDING','CONFIRMED','CHECKED_IN','CHECKED_OUT')
   AND nums.n < DATEDIFF(r.check_out_date, r.check_in_date);

-- Check-in record for the two guests currently in house
INSERT INTO check_ins (reservation_id, checked_in_at, checked_in_by, id_verified, notes)
SELECT r.id, NOW() - INTERVAL 2 HOUR, u.id, 1, 'ID verified at desk'
  FROM reservations r JOIN users u ON u.username = 'reception'
 WHERE r.confirmation_number = 'HMS-20261123-0001'
UNION ALL
SELECT r.id, NOW() - INTERVAL 1 HOUR, u.id, 1, 'ID verified at desk'
  FROM reservations r JOIN users u ON u.username = 'reception'
 WHERE r.confirmation_number = 'HMS-20261124-0002';

-- Room status: occupied for in-house guests, cleaning after the checked-out stay
UPDATE rooms SET status = 'OCCUPIED' WHERE room_number IN ('101', '206');
UPDATE rooms SET status = 'RESERVED' WHERE room_number = '301';
UPDATE rooms SET status = 'CLEANING' WHERE room_number = '102';
UPDATE rooms SET status = 'MAINTENANCE' WHERE room_number = '310';

-- ---------------------------------------------------------------------------
-- Restaurant: menu, orders
-- ---------------------------------------------------------------------------
INSERT INTO menu_items (category_id, name, price, available)
SELECT c.id, 'Continental Breakfast', 650.00, 1 FROM menu_categories c WHERE c.name = 'Breakfast'
UNION ALL SELECT c.id, 'Club Sandwich', 450.00, 1 FROM menu_categories c WHERE c.name = 'Snacks'
UNION ALL SELECT c.id, 'Chicken Biryani', 650.00, 1 FROM menu_categories c WHERE c.name = 'Main Course'
UNION ALL SELECT c.id, 'Grilled Fish', 1200.00, 1 FROM menu_categories c WHERE c.name = 'Main Course'
UNION ALL SELECT c.id, 'Fresh Juice', 300.00, 1 FROM menu_categories c WHERE c.name = 'Beverages'
UNION ALL SELECT c.id, 'Espresso', 180.00, 1 FROM menu_categories c WHERE c.name = 'Beverages'
UNION ALL SELECT c.id, 'Mineral Water', 80.00, 1 FROM menu_categories c WHERE c.name = 'Beverages'
UNION ALL SELECT c.id, 'Chocolate Lava Cake', 380.00, 0 FROM menu_categories c WHERE c.name = 'Desserts';

-- Order for room 206 (Sara Ahmed): 1 Grilled Fish + 2 Fresh Juice = 1800, posted to her bill
INSERT INTO restaurant_orders (order_number, room_id, reservation_id, status, total_amount, posted_to_invoice, placed_by, placed_at, served_at)
SELECT 'ORD-20261125-0001', rm.id, r.id, 'SERVED', 1800.00, 1, u.id, NOW() - INTERVAL 3 HOUR, NOW() - INTERVAL 2 HOUR
  FROM rooms rm JOIN reservations r ON r.confirmation_number = 'HMS-20261124-0002'
  JOIN users u ON u.username = 'restaurant'
 WHERE rm.room_number = '206';

INSERT INTO restaurant_order_items (order_id, menu_item_id, item_name_snapshot, quantity, unit_price, line_total)
SELECT o.id, mi.id, mi.name, 1, 1200.00, 1200.00 FROM restaurant_orders o JOIN menu_items mi ON mi.name = 'Grilled Fish'
 WHERE o.order_number = 'ORD-20261125-0001'
UNION ALL
SELECT o.id, mi.id, mi.name, 2, 300.00, 600.00 FROM restaurant_orders o JOIN menu_items mi ON mi.name = 'Fresh Juice'
 WHERE o.order_number = 'ORD-20261125-0001';

-- Order for room 102 (Mehedi Hasan): 2 Club Sandwich = 900, posted to his bill
INSERT INTO restaurant_orders (order_number, room_id, reservation_id, status, total_amount, posted_to_invoice, placed_by, placed_at, served_at)
SELECT 'ORD-20261122-0002', rm.id, r.id, 'SERVED', 900.00, 1, u.id, NOW() - INTERVAL 4 DAY, NOW() - INTERVAL 4 DAY + INTERVAL 30 MINUTE
  FROM rooms rm JOIN reservations r ON r.confirmation_number = 'HMS-20261120-0004'
  JOIN users u ON u.username = 'restaurant'
 WHERE rm.room_number = '102';

INSERT INTO restaurant_order_items (order_id, menu_item_id, item_name_snapshot, quantity, unit_price, line_total)
SELECT o.id, mi.id, mi.name, 2, 450.00, 900.00 FROM restaurant_orders o JOIN menu_items mi ON mi.name = 'Club Sandwich'
 WHERE o.order_number = 'ORD-20261122-0002';

-- Walk-in table order (not billed to a room): PLACED, unposted
INSERT INTO restaurant_orders (order_number, room_id, reservation_id, table_label, status, total_amount, posted_to_invoice, placed_by)
SELECT 'ORD-20261125-0003', NULL, NULL, 'T-04', 'PLACED', 830.00, 0, u.id FROM users u WHERE u.username = 'restaurant';

INSERT INTO restaurant_order_items (order_id, menu_item_id, item_name_snapshot, quantity, unit_price, line_total)
SELECT o.id, mi.id, mi.name, 1, 650.00, 650.00 FROM restaurant_orders o JOIN menu_items mi ON mi.name = 'Chicken Biryani'
 WHERE o.order_number = 'ORD-20261125-0003'
UNION ALL
SELECT o.id, mi.id, mi.name, 1, 180.00, 180.00 FROM restaurant_orders o JOIN menu_items mi ON mi.name = 'Espresso'
 WHERE o.order_number = 'ORD-20261125-0003';

-- ---------------------------------------------------------------------------
-- Billing
--   INV-A  Sara Ahmed (in house): room 2 nights x 7500 = 15000? No: stay is 3 nights x 7500 = 22500
--          restaurant 1800, subtotal 24300, tax 10% = 2430, total 26730
--          advance payment 5000 by card -> PARTIALLY_PAID, balance 21730
--   INV-B  Mehedi Hasan (checked out): room 3 nights x 3500 = 10500, restaurant 900
--          subtotal 11400, tax 10% = 1140, total 12540, paid in full by cash -> PAID
-- ---------------------------------------------------------------------------
INSERT INTO invoices (invoice_number, reservation_id, guest_id, status, subtotal, tax_rate, tax_amount,
                      discount_amount, total_amount, paid_amount, balance_due, issued_at, created_by)
SELECT 'INV-20261124-0001', r.id, r.guest_id, 'PARTIALLY_PAID', 24300.00, 10.00, 2430.00,
       0, 26730.00, 5000.00, 21730.00, NOW() - INTERVAL 1 DAY, u.id
  FROM reservations r JOIN users u ON u.username = 'reception'
 WHERE r.confirmation_number = 'HMS-20261124-0002'
UNION ALL
SELECT 'INV-20261120-0002', r.id, r.guest_id, 'PAID', 11400.00, 10.00, 1140.00,
       0, 12540.00, 12540.00, 0.00, NOW() - INTERVAL 2 DAY, u.id
  FROM reservations r JOIN users u ON u.username = 'reception'
 WHERE r.confirmation_number = 'HMS-20261120-0004';

-- Invoice items for INV-20261124-0001 (Sara Ahmed)
INSERT INTO invoice_items (invoice_id, item_type, description, room_id, restaurant_order_id, quantity, unit_price, line_total)
SELECT i.id, 'ROOM', 'Super Deluxe room 206, 3 nights', rm.id, NULL, 3, 7500.00, 22500.00
  FROM invoices i JOIN rooms rm ON rm.room_number = '206' WHERE i.invoice_number = 'INV-20261124-0001'
UNION ALL
SELECT i.id, 'RESTAURANT', 'Restaurant order ORD-20261125-0001', NULL, o.id, 1, 1800.00, 1800.00
  FROM invoices i JOIN restaurant_orders o ON o.order_number = 'ORD-20261125-0001'
 WHERE i.invoice_number = 'INV-20261124-0001';

-- Invoice items for INV-20261120-0002 (Mehedi Hasan)
INSERT INTO invoice_items (invoice_id, item_type, description, room_id, restaurant_order_id, quantity, unit_price, line_total)
SELECT i.id, 'ROOM', 'Standard room 102, 3 nights', rm.id, NULL, 3, 3500.00, 10500.00
  FROM invoices i JOIN rooms rm ON rm.room_number = '102' WHERE i.invoice_number = 'INV-20261120-0002'
UNION ALL
SELECT i.id, 'RESTAURANT', 'Restaurant order ORD-20261122-0002', NULL, o.id, 1, 900.00, 900.00
  FROM invoices i JOIN restaurant_orders o ON o.order_number = 'ORD-20261122-0002'
 WHERE i.invoice_number = 'INV-20261120-0002';

-- Payments
INSERT INTO payments (invoice_id, amount, method, reference, status, paid_at, received_by)
SELECT i.id, 5000.00, 'CARD', 'CARD-TXN-7781', 'COMPLETED', NOW() - INTERVAL 1 DAY, u.id
  FROM invoices i JOIN users u ON u.username = 'reception' WHERE i.invoice_number = 'INV-20261124-0001'
UNION ALL
SELECT i.id, 12540.00, 'CASH', 'RCPT-0002', 'COMPLETED', NOW() - INTERVAL 2 DAY, u.id
  FROM invoices i JOIN users u ON u.username = 'accounts' WHERE i.invoice_number = 'INV-20261120-0002';

-- Check-out record for Mehedi Hasan
INSERT INTO check_outs (reservation_id, invoice_id, checked_out_at, checked_out_by)
SELECT r.id, i.id, NOW() - INTERVAL 2 DAY, u.id
  FROM reservations r JOIN invoices i ON i.reservation_id = r.id AND i.invoice_number = 'INV-20261120-0002'
  JOIN users u ON u.username = 'reception'
 WHERE r.confirmation_number = 'HMS-20261120-0004';

-- ---------------------------------------------------------------------------
-- Housekeeping and maintenance
-- ---------------------------------------------------------------------------
INSERT INTO housekeeping_tasks (room_id, assigned_employee_id, task_type, status, scheduled_date, started_at, completed_at, notes, created_by)
SELECT rm.id, e.id, 'CLEANING', 'PENDING', CURDATE(), NULL, NULL, 'Post check-out clean', u.id
  FROM rooms rm
  JOIN employees e ON e.full_name = 'Jahanara Begum'
  JOIN users u ON u.username = 'housekeeping'
 WHERE rm.room_number = '102'
UNION ALL
SELECT rm.id, NULL, 'INSPECTION', 'PENDING', CURDATE(), NULL, NULL, 'Pre-arrival inspection for VIP', u.id
  FROM rooms rm JOIN users u ON u.username = 'housekeeping'
 WHERE rm.room_number = '306';

INSERT INTO maintenance_requests (room_id, reported_by, priority, description, status, created_at)
SELECT rm.id, u.id, 'URGENT', 'Water leak from bathroom ceiling. Room closed.', 'IN_PROGRESS', NOW() - INTERVAL 6 HOUR
  FROM rooms rm JOIN users u ON u.username = 'housekeeping' WHERE rm.room_number = '310'
UNION ALL
SELECT rm.id, u.id, 'LOW', 'Bedside lamp flickers', 'OPEN', NOW() - INTERVAL 1 DAY
  FROM rooms rm JOIN users u ON u.username = 'housekeeping' WHERE rm.room_number = '205';

-- ---------------------------------------------------------------------------
-- Inventory and suppliers
-- ---------------------------------------------------------------------------
INSERT INTO suppliers (name, contact_person, phone, email, address) VALUES
 ('Dhaka Linen House', 'Mizan Rahman', '01900000001', 'sales@dhakalinen.example', 'Mirpur, Dhaka'),
 ('Fresh Farm Foods',  'Rubina Akter', '01900000002', 'orders@freshfarm.example', 'Karwan Bazar, Dhaka');

INSERT INTO inventory_items (sku, name, category_id, unit, quantity_on_hand, reorder_level, unit_cost, supplier_id)
SELECT 'LIN-TOW-001', 'Bath towel', c.id, 'piece', 80, 30, 350.00, s.id
  FROM inventory_categories c JOIN suppliers s ON s.name = 'Dhaka Linen House' WHERE c.name = 'Linen'
UNION ALL
SELECT 'LIN-BED-002', 'Bed sheet (queen)', c.id, 'piece', 25, 40, 900.00, s.id
  FROM inventory_categories c JOIN suppliers s ON s.name = 'Dhaka Linen House' WHERE c.name = 'Linen'
UNION ALL
SELECT 'CLN-DET-001', 'Floor detergent', c.id, 'litre', 45, 20, 120.00, NULL
  FROM inventory_categories c WHERE c.name = 'Cleaning Supplies'
UNION ALL
SELECT 'TOI-SOP-001', 'Guest soap bar', c.id, 'piece', 300, 100, 25.00, NULL
  FROM inventory_categories c WHERE c.name = 'Toiletries'
UNION ALL
SELECT 'FNB-MLK-001', 'Fresh milk', c.id, 'litre', 12, 15, 110.00, s.id
  FROM inventory_categories c JOIN suppliers s ON s.name = 'Fresh Farm Foods' WHERE c.name = 'Food and Beverage Stock';

-- Movements that explain the on-hand figures above.
-- Bath towel: in 100, out 20 -> 80.  Bed sheet: in 25, out 0 -> 25.
-- Floor detergent: in 50, out 5 -> 45.  Guest soap: in 300, out 0 -> 300.
-- Fresh milk: in 20, out 8 -> 12.
INSERT INTO stock_transactions (item_id, txn_type, quantity, supplier_id, reference, created_by, created_at)
SELECT i.id, 'STOCK_IN', 100, i.supplier_id, 'GRN-1001', u.id, NOW() - INTERVAL 10 DAY
  FROM inventory_items i JOIN users u ON u.username = 'manager' WHERE i.sku = 'LIN-TOW-001'
UNION ALL
SELECT i.id, 'STOCK_OUT', 20, NULL, 'Room replacement, floor 1', u.id, NOW() - INTERVAL 3 DAY
  FROM inventory_items i JOIN users u ON u.username = 'manager' WHERE i.sku = 'LIN-TOW-001'
UNION ALL
SELECT i.id, 'STOCK_IN', 25, i.supplier_id, 'GRN-1002', u.id, NOW() - INTERVAL 12 DAY
  FROM inventory_items i JOIN users u ON u.username = 'manager' WHERE i.sku = 'LIN-BED-002'
UNION ALL
SELECT i.id, 'STOCK_IN', 50, NULL, 'PO-2201', u.id, NOW() - INTERVAL 9 DAY
  FROM inventory_items i JOIN users u ON u.username = 'manager' WHERE i.sku = 'CLN-DET-001'
UNION ALL
SELECT i.id, 'STOCK_OUT', 5, NULL, 'Floor cleaning, week 47', u.id, NOW() - INTERVAL 2 DAY
  FROM inventory_items i JOIN users u ON u.username = 'manager' WHERE i.sku = 'CLN-DET-001'
UNION ALL
SELECT i.id, 'STOCK_IN', 300, NULL, 'PO-2202', u.id, NOW() - INTERVAL 9 DAY
  FROM inventory_items i JOIN users u ON u.username = 'manager' WHERE i.sku = 'TOI-SOP-001'
UNION ALL
SELECT i.id, 'STOCK_IN', 20, i.supplier_id, 'GRN-1010', u.id, NOW() - INTERVAL 4 DAY
  FROM inventory_items i JOIN users u ON u.username = 'manager' WHERE i.sku = 'FNB-MLK-001'
UNION ALL
SELECT i.id, 'STOCK_OUT', 8, NULL, 'Breakfast service', u.id, NOW() - INTERVAL 1 DAY
  FROM inventory_items i JOIN users u ON u.username = 'manager' WHERE i.sku = 'FNB-MLK-001';

-- ---------------------------------------------------------------------------
-- Staff records: attendance (today), a pending leave request, one performance review
-- ---------------------------------------------------------------------------
INSERT INTO attendance (employee_id, work_date, check_in_time, check_out_time, status)
SELECT e.id, CURDATE(), CONCAT(CURDATE(), ' 08:55:00'), NULL, 'PRESENT' FROM employees e WHERE e.full_name = 'Nadia Karim'
UNION ALL
SELECT e.id, CURDATE(), CONCAT(CURDATE(), ' 09:20:00'), NULL, 'LATE' FROM employees e WHERE e.full_name = 'Kamal Hossain'
UNION ALL
SELECT e.id, CURDATE(), CONCAT(CURDATE(), ' 14:00:00'), NULL, 'PRESENT' FROM employees e WHERE e.full_name = 'Rahim Uddin'
UNION ALL
SELECT e.id, CURDATE(), NULL, NULL, 'ABSENT' FROM employees e WHERE e.full_name = 'Shahin Mia';

INSERT INTO leaves (employee_id, leave_type, start_date, end_date, reason, status)
SELECT e.id, 'CASUAL', DATE_ADD(CURDATE(), INTERVAL 10 DAY), DATE_ADD(CURDATE(), INTERVAL 11 DAY),
       'Family event', 'PENDING'
  FROM employees e WHERE e.full_name = 'Tanvir Ahmed';

INSERT INTO staff_performance (employee_id, period_start, period_end, score, comment, recorded_by)
SELECT e.id, '2026-07-01', '2026-09-30', 87.50, 'Strong guest feedback; cleaning schedule kept on time', u.id
  FROM employees e JOIN users u ON u.username = 'manager' WHERE e.full_name = 'Kamal Hossain';

-- ---------------------------------------------------------------------------
-- Expenses and notifications
-- ---------------------------------------------------------------------------
INSERT INTO expenses (category, description, amount, expense_date, recorded_by)
SELECT 'Utilities', 'Electricity bill, November', 84500.00, '2026-11-05', u.id FROM users u WHERE u.username = 'accounts'
UNION ALL
SELECT 'Supplies', 'Linen purchase (GRN-1002)', 22500.00, '2026-11-13', u.id FROM users u WHERE u.username = 'accounts';

INSERT INTO notifications (user_id, title, message, is_read)
SELECT u.id, 'Room 310 under maintenance', 'Urgent water leak request is in progress. Room is closed.', 0
  FROM users u WHERE u.username = 'manager'
UNION ALL
SELECT u.id, 'Room 102 ready soon', 'Post check-out cleaning is scheduled for today.', 0
  FROM users u WHERE u.username = 'housekeeping';

-- ---------------------------------------------------------------------------
-- Audit trail examples (the table is append-only; these rows are the only ones)
-- ---------------------------------------------------------------------------
INSERT INTO audit_logs (user_id, username_snapshot, action, entity_type, entity_id, detail, created_at)
SELECT u.id, u.username, 'LOGIN_SUCCESS', 'USER', u.id, 'Login from workstation RECEPTION-1', NOW() - INTERVAL 3 HOUR
  FROM users u WHERE u.username = 'reception'
UNION ALL
SELECT u.id, u.username, 'CHECK_IN', 'RESERVATION', r.id, 'Reservation HMS-20261123-0001, room 101', NOW() - INTERVAL 2 HOUR
  FROM users u JOIN reservations r ON r.confirmation_number = 'HMS-20261123-0001' WHERE u.username = 'reception'
UNION ALL
SELECT u.id, u.username, 'PAYMENT_RECORDED', 'INVOICE', i.id, 'INV-20261120-0002 paid in full, 12540.00', NOW() - INTERVAL 2 DAY
  FROM users u JOIN invoices i ON i.invoice_number = 'INV-20261120-0002' WHERE u.username = 'accounts';
