-- ============================================================================
-- Reference data: roles, permissions, room types, amenities, departments,
-- menu categories, inventory categories, default settings.
-- Safe to run on a fresh schema. Required before 03_sample_data.sql.
-- ============================================================================

USE hotel_management;

-- ---------------------------------------------------------------------------
-- Roles (matches the six roles in Phase 1 section 7)
-- ---------------------------------------------------------------------------
INSERT INTO roles (code, name, description) VALUES
 ('ADMIN',        'Administrator',        'Full system access, user and role management'),
 ('MANAGER',      'Manager',              'Operations dashboard, staff, reports, read-only finance'),
 ('RECEPTIONIST', 'Receptionist',         'Guests, reservations, check-in and check-out, billing'),
 ('ACCOUNTANT',   'Accountant',           'Payments, refunds, invoices, financial reports'),
 ('HOUSEKEEPING', 'Housekeeping Staff',   'Assigned cleaning tasks and maintenance reports'),
 ('RESTAURANT',   'Restaurant Staff',     'Menu, restaurant orders, room-service charges');

-- ---------------------------------------------------------------------------
-- Permissions (codes are checked by AuthorizationService)
-- ---------------------------------------------------------------------------
INSERT INTO permissions (code, description) VALUES
 ('USER_MANAGE',          'Create, update, deactivate users and assign roles'),
 ('SETTINGS_MANAGE',      'Change hotel settings'),
 ('SETTINGS_VIEW',        'View hotel settings'),
 ('DASHBOARD_VIEW',       'View the main dashboard'),
 ('ROOM_VIEW',            'View rooms and availability'),
 ('ROOM_MANAGE',          'Create, update, deactivate rooms and room types'),
 ('ROOM_STATUS_UPDATE',   'Change room status (cleaning, ready, maintenance)'),
 ('GUEST_VIEW',           'View guest profiles'),
 ('GUEST_MANAGE',         'Register and edit guests'),
 ('RESERVATION_VIEW',     'View reservations'),
 ('RESERVATION_MANAGE',   'Create, modify and cancel reservations'),
 ('CHECKIN_CHECKOUT',     'Check guests in and out'),
 ('INVOICE_VIEW',         'View invoices'),
 ('INVOICE_MANAGE',       'Create invoices and add charges'),
 ('PAYMENT_MANAGE',       'Record payments'),
 ('REFUND_MANAGE',        'Process refunds'),
 ('FINANCE_VIEW',         'View financial figures and payment history'),
 ('HOUSEKEEPING_MANAGE',  'Assign and manage housekeeping tasks'),
 ('HOUSEKEEPING_OWN',     'View and update own assigned housekeeping tasks'),
 ('MAINTENANCE_REPORT',   'Report maintenance requests'),
 ('MAINTENANCE_MANAGE',   'Triage and resolve maintenance requests'),
 ('MENU_MANAGE',          'Manage menu categories and items'),
 ('RESTAURANT_ORDER',     'Place and track restaurant orders'),
 ('STAFF_MANAGE',         'Manage employees, attendance, leave and performance'),
 ('SALARY_VIEW',          'View employee salaries'),
 ('INVENTORY_MANAGE',     'Manage inventory items, suppliers and stock movements'),
 ('REPORT_VIEW',          'View reports'),
 ('REPORT_EXPORT',        'Export reports to PDF and CSV'),
 ('AUDIT_VIEW',           'View the audit log');

-- Role to permission mapping. Administrator gets every permission.
INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r CROSS JOIN permissions p WHERE r.code = 'ADMIN';

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.code IN (
    'DASHBOARD_VIEW','ROOM_VIEW','ROOM_STATUS_UPDATE','GUEST_VIEW','RESERVATION_VIEW',
    'FINANCE_VIEW','HOUSEKEEPING_MANAGE','MAINTENANCE_MANAGE','STAFF_MANAGE','SETTINGS_VIEW',
    'REPORT_VIEW','REPORT_EXPORT','AUDIT_VIEW','ROOM_MANAGE','INVENTORY_MANAGE')
WHERE r.code = 'MANAGER';

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.code IN (
    'DASHBOARD_VIEW','ROOM_VIEW','ROOM_STATUS_UPDATE','GUEST_VIEW','GUEST_MANAGE',
    'RESERVATION_VIEW','RESERVATION_MANAGE','CHECKIN_CHECKOUT','INVOICE_VIEW','INVOICE_MANAGE',
    'PAYMENT_MANAGE','MAINTENANCE_REPORT','REPORT_VIEW')
WHERE r.code = 'RECEPTIONIST';

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.code IN (
    'DASHBOARD_VIEW','ROOM_VIEW','GUEST_VIEW','RESERVATION_VIEW','INVOICE_VIEW','INVOICE_MANAGE',
    'PAYMENT_MANAGE','REFUND_MANAGE','FINANCE_VIEW','REPORT_VIEW','REPORT_EXPORT','AUDIT_VIEW')
WHERE r.code = 'ACCOUNTANT';

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.code IN (
    'ROOM_VIEW','ROOM_STATUS_UPDATE','HOUSEKEEPING_OWN','MAINTENANCE_REPORT')
WHERE r.code = 'HOUSEKEEPING';

INSERT INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON p.code IN (
    'MENU_MANAGE','RESTAURANT_ORDER','GUEST_VIEW','INVENTORY_MANAGE','INVOICE_MANAGE')
WHERE r.code = 'RESTAURANT';

-- ---------------------------------------------------------------------------
-- Room types (categories from Phase 1 FR-03)
-- Prices are placeholders in the hotel's currency (set in hotel_settings).
-- ---------------------------------------------------------------------------
INSERT INTO room_types (code, name, default_price, default_capacity, description) VALUES
 ('STANDARD',           'Standard',           3500.00,  2, 'Comfortable room with queen bed'),
 ('DELUXE',             'Deluxe',             5500.00,  2, 'Larger room with city view'),
 ('SUPER_DELUXE',       'Super Deluxe',       7500.00,  3, 'Spacious room with sitting area'),
 ('EXECUTIVE',          'Executive',         10000.00,  2, 'Executive room with work desk and lounge access'),
 ('SUITE',              'Suite',             14000.00,  4, 'Separate living room and bedroom'),
 ('PRESIDENTIAL_SUITE', 'Presidential Suite', 30000.00, 4, 'Top floor suite with terrace and butler service');

-- ---------------------------------------------------------------------------
-- Room amenities catalogue
-- ---------------------------------------------------------------------------
INSERT INTO room_amenities (name) VALUES
 ('Air conditioning'), ('Wi-Fi'), ('Flat-screen TV'), ('Mini bar'),
 ('Safe'), ('Bathtub'), ('Balcony'), ('Work desk'), ('Coffee machine');

-- ---------------------------------------------------------------------------
-- Departments
-- ---------------------------------------------------------------------------
INSERT INTO departments (name) VALUES
 ('Management'), ('Front Office'), ('Housekeeping'), ('Food and Beverage'),
 ('Accounts'), ('Maintenance');

-- ---------------------------------------------------------------------------
-- Menu categories
-- ---------------------------------------------------------------------------
INSERT INTO menu_categories (name, sort_order) VALUES
 ('Breakfast', 1), ('Main Course', 2), ('Snacks', 3), ('Beverages', 4), ('Desserts', 5);

-- ---------------------------------------------------------------------------
-- Inventory categories
-- ---------------------------------------------------------------------------
INSERT INTO inventory_categories (name) VALUES
 ('Linen'), ('Cleaning Supplies'), ('Toiletries'), ('Food and Beverage Stock');

-- ---------------------------------------------------------------------------
-- Hotel settings (editable by Administrator; read by billing and check-in)
-- ---------------------------------------------------------------------------
INSERT INTO hotel_settings (setting_key, setting_value, description) VALUES
 ('hotel.name',            'Sample Grand Hotel', 'Name printed on invoices and reports'),
 ('hotel.currency',        'BDT',                'Currency code. Placeholder until confirmed.'),
 ('billing.tax_rate',      '10.00',              'Tax percentage applied to invoices'),
 ('checkin.default_time',  '14:00',              'Default check-in time'),
 ('checkout.default_time', '12:00',              'Default check-out time'),
 ('auth.max_failed_logins','5',                  'Failed logins before the account is locked'),
 ('auth.lock_minutes',     '15',                 'Account lock duration in minutes'),
 ('auth.session_minutes',  '30',                 'Idle timeout for a session in minutes'),
 ('housekeeping.stuck_hours', '4',               'Hours in CLEANING before a room is flagged');
