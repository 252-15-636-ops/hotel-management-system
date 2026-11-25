-- ============================================================================
-- Hotel Management System - MySQL 8.x schema
-- Phase 3 deliverable.
--
-- Run order:  01_schema.sql  ->  02_reference_data.sql  ->  03_sample_data.sql
-- Re-running this file drops and recreates every table (fresh install only).
--
-- Conventions
--   * Primary keys: BIGINT UNSIGNED AUTO_INCREMENT
--   * Money: DECIMAL(12,2). Never FLOAT or DOUBLE.
--   * Timestamps: DATETIME, created_at defaults to CURRENT_TIMESTAMP
--   * Enums are used only for closed sets of states (status, method, role codes
--     that never change at runtime). Lookup tables are used for editable lists.
--   * Charset utf8mb4 / utf8mb4_unicode_ci
-- ============================================================================

CREATE DATABASE IF NOT EXISTS hotel_management
    CHARACTER SET utf8mb4
    COLLATE utf8mb4_unicode_ci;

USE hotel_management;

SET FOREIGN_KEY_CHECKS = 0;
DROP TABLE IF EXISTS audit_logs, notifications, hotel_settings, expenses,
    stock_transactions, inventory_items, inventory_categories, suppliers,
    restaurant_order_items, restaurant_orders, menu_items, menu_categories,
    maintenance_requests, housekeeping_tasks, check_outs, refunds, payments,
    invoice_items, invoices, check_ins, room_nights, reservation_rooms,
    reservations, room_images, room_amenity_map, room_amenities, rooms,
    room_types, guests, staff_performance, leaves, attendance, employees,
    departments, users, role_permissions, permissions, roles;
SET FOREIGN_KEY_CHECKS = 1;

-- ---------------------------------------------------------------------------
-- 1. Security: roles, permissions, users
-- ---------------------------------------------------------------------------

CREATE TABLE roles (
    id          BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    code        VARCHAR(30)  NOT NULL,
    name        VARCHAR(60)  NOT NULL,
    description VARCHAR(255),
    CONSTRAINT uq_roles_code UNIQUE (code)
) ENGINE = InnoDB;

CREATE TABLE permissions (
    id          BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    code        VARCHAR(60)  NOT NULL,
    description VARCHAR(255),
    CONSTRAINT uq_permissions_code UNIQUE (code)
) ENGINE = InnoDB;

CREATE TABLE role_permissions (
    role_id       BIGINT UNSIGNED NOT NULL,
    permission_id BIGINT UNSIGNED NOT NULL,
    PRIMARY KEY (role_id, permission_id),
    CONSTRAINT fk_rp_role       FOREIGN KEY (role_id)       REFERENCES roles (id)       ON DELETE CASCADE,
    CONSTRAINT fk_rp_permission FOREIGN KEY (permission_id) REFERENCES permissions (id) ON DELETE CASCADE
) ENGINE = InnoDB;

CREATE TABLE users (
    id              BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    username        VARCHAR(50)  NOT NULL,
    password_hash   VARCHAR(100) NOT NULL,            -- BCrypt, never plain text
    full_name       VARCHAR(120) NOT NULL,
    email           VARCHAR(120),
    role_id         BIGINT UNSIGNED NOT NULL,
    active          TINYINT(1)   NOT NULL DEFAULT 1,
    failed_attempts INT UNSIGNED NOT NULL DEFAULT 0,
    locked_until    DATETIME,
    last_login_at   DATETIME,
    created_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT uq_users_username UNIQUE (username),
    CONSTRAINT uq_users_email    UNIQUE (email),
    CONSTRAINT fk_users_role     FOREIGN KEY (role_id) REFERENCES roles (id),
    CONSTRAINT ck_users_active   CHECK (active IN (0, 1)),
    CONSTRAINT ck_users_attempts CHECK (failed_attempts <= 100)
) ENGINE = InnoDB;

CREATE INDEX idx_users_role ON users (role_id);

-- ---------------------------------------------------------------------------
-- 2. Staff: departments, employees, attendance, leave, performance
-- ---------------------------------------------------------------------------

CREATE TABLE departments (
    id   BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(80) NOT NULL,
    CONSTRAINT uq_departments_name UNIQUE (name)
) ENGINE = InnoDB;

CREATE TABLE employees (
    id             BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    user_id        BIGINT UNSIGNED,                    -- optional login account
    department_id  BIGINT UNSIGNED NOT NULL,
    full_name      VARCHAR(120)    NOT NULL,
    phone          VARCHAR(20),
    designation    VARCHAR(80)     NOT NULL,
    monthly_salary DECIMAL(12,2)   NOT NULL,
    joined_on      DATE            NOT NULL,
    status         ENUM('ACTIVE','ON_LEAVE','TERMINATED') NOT NULL DEFAULT 'ACTIVE',
    CONSTRAINT uq_employees_user  UNIQUE (user_id),
    CONSTRAINT fk_employees_user  FOREIGN KEY (user_id)       REFERENCES users (id)       ON DELETE SET NULL,
    CONSTRAINT fk_employees_dept  FOREIGN KEY (department_id) REFERENCES departments (id),
    CONSTRAINT ck_employees_salary CHECK (monthly_salary >= 0)
) ENGINE = InnoDB;

CREATE INDEX idx_employees_department ON employees (department_id, status);

CREATE TABLE attendance (
    id             BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    employee_id    BIGINT UNSIGNED NOT NULL,
    work_date      DATE            NOT NULL,
    check_in_time  DATETIME,
    check_out_time DATETIME,
    status         ENUM('PRESENT','ABSENT','LATE','ON_LEAVE') NOT NULL,
    CONSTRAINT uq_attendance_employee_day UNIQUE (employee_id, work_date),
    CONSTRAINT fk_attendance_employee     FOREIGN KEY (employee_id) REFERENCES employees (id) ON DELETE CASCADE,
    CONSTRAINT ck_attendance_times CHECK (check_out_time IS NULL OR check_in_time IS NULL OR check_out_time >= check_in_time)
) ENGINE = InnoDB;

CREATE INDEX idx_attendance_date ON attendance (work_date);

CREATE TABLE leaves (
    id          BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    employee_id BIGINT UNSIGNED NOT NULL,
    leave_type  ENUM('ANNUAL','SICK','CASUAL','UNPAID') NOT NULL,
    start_date  DATE NOT NULL,
    end_date    DATE NOT NULL,
    reason      VARCHAR(255),
    status      ENUM('PENDING','APPROVED','REJECTED') NOT NULL DEFAULT 'PENDING',
    decided_by  BIGINT UNSIGNED,
    decided_at  DATETIME,
    CONSTRAINT fk_leaves_employee FOREIGN KEY (employee_id) REFERENCES employees (id) ON DELETE CASCADE,
    CONSTRAINT fk_leaves_decided  FOREIGN KEY (decided_by)  REFERENCES users (id)     ON DELETE SET NULL,
    CONSTRAINT ck_leaves_dates CHECK (end_date >= start_date)
) ENGINE = InnoDB;

CREATE INDEX idx_leaves_employee_status ON leaves (employee_id, status);

CREATE TABLE staff_performance (
    id           BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    employee_id  BIGINT UNSIGNED NOT NULL,
    period_start DATE NOT NULL,
    period_end   DATE NOT NULL,
    score        DECIMAL(5,2) NOT NULL,
    comment      VARCHAR(500),
    recorded_by  BIGINT UNSIGNED,
    recorded_at  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_perf_employee FOREIGN KEY (employee_id) REFERENCES employees (id) ON DELETE CASCADE,
    CONSTRAINT fk_perf_user     FOREIGN KEY (recorded_by) REFERENCES users (id)     ON DELETE SET NULL,
    CONSTRAINT ck_perf_period   CHECK (period_end >= period_start),
    CONSTRAINT ck_perf_score    CHECK (score BETWEEN 0 AND 100)
) ENGINE = InnoDB;

-- ---------------------------------------------------------------------------
-- 3. Guests
-- ---------------------------------------------------------------------------

CREATE TABLE guests (
    id          BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    full_name   VARCHAR(120) NOT NULL,
    phone       VARCHAR(20)  NOT NULL,
    email       VARCHAR(120),
    address     VARCHAR(255),
    nationality VARCHAR(60),
    id_type     ENUM('PASSPORT','NID','DRIVING_LICENSE','OTHER'),
    id_number   VARCHAR(50),
    created_at  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT uq_guests_identity UNIQUE (id_type, id_number),   -- NULLs allowed, so guests without ID are possible
    CONSTRAINT ck_guests_id_pair CHECK ((id_type IS NULL AND id_number IS NULL) OR (id_type IS NOT NULL AND id_number IS NOT NULL))
) ENGINE = InnoDB;

CREATE INDEX idx_guests_name  ON guests (full_name);
CREATE INDEX idx_guests_phone ON guests (phone);

-- ---------------------------------------------------------------------------
-- 4. Rooms
-- ---------------------------------------------------------------------------

CREATE TABLE room_types (
    id               BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    code             VARCHAR(30)  NOT NULL,
    name             VARCHAR(60)  NOT NULL,
    default_price    DECIMAL(12,2) NOT NULL,
    default_capacity TINYINT UNSIGNED NOT NULL,
    description      VARCHAR(255),
    CONSTRAINT uq_room_types_code UNIQUE (code),
    CONSTRAINT ck_room_types_price    CHECK (default_price >= 0),
    CONSTRAINT ck_room_types_capacity CHECK (default_capacity >= 1)
) ENGINE = InnoDB;

CREATE TABLE rooms (
    id              BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    room_number     VARCHAR(10)  NOT NULL,
    floor           SMALLINT     NOT NULL,
    room_type_id    BIGINT UNSIGNED NOT NULL,
    capacity        TINYINT UNSIGNED NOT NULL,
    bed_configuration VARCHAR(60),
    price_per_night DECIMAL(12,2) NOT NULL,
    status          ENUM('AVAILABLE','RESERVED','OCCUPIED','CLEANING','MAINTENANCE') NOT NULL DEFAULT 'AVAILABLE',
    active          TINYINT(1)   NOT NULL DEFAULT 1,
    description     VARCHAR(255),
    created_at      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT uq_rooms_number   UNIQUE (room_number),
    CONSTRAINT fk_rooms_type     FOREIGN KEY (room_type_id) REFERENCES room_types (id),
    CONSTRAINT ck_rooms_capacity CHECK (capacity >= 1),
    CONSTRAINT ck_rooms_price    CHECK (price_per_night >= 0),
    CONSTRAINT ck_rooms_active   CHECK (active IN (0, 1))
) ENGINE = InnoDB;

CREATE INDEX idx_rooms_status      ON rooms (status, active);
CREATE INDEX idx_rooms_type_status ON rooms (room_type_id, status);

CREATE TABLE room_amenities (
    id   BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(60) NOT NULL,
    CONSTRAINT uq_room_amenities_name UNIQUE (name)
) ENGINE = InnoDB;

CREATE TABLE room_amenity_map (
    room_id    BIGINT UNSIGNED NOT NULL,
    amenity_id BIGINT UNSIGNED NOT NULL,
    PRIMARY KEY (room_id, amenity_id),
    CONSTRAINT fk_ram_room    FOREIGN KEY (room_id)    REFERENCES rooms (id)           ON DELETE CASCADE,
    CONSTRAINT fk_ram_amenity FOREIGN KEY (amenity_id) REFERENCES room_amenities (id) ON DELETE CASCADE
) ENGINE = InnoDB;

CREATE TABLE room_images (
    id         BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    room_id    BIGINT UNSIGNED NOT NULL,
    file_path  VARCHAR(255) NOT NULL,
    caption    VARCHAR(120),
    sort_order INT NOT NULL DEFAULT 0,
    CONSTRAINT fk_room_images_room FOREIGN KEY (room_id) REFERENCES rooms (id) ON DELETE CASCADE
) ENGINE = InnoDB;

CREATE INDEX idx_room_images_room ON room_images (room_id, sort_order);

-- ---------------------------------------------------------------------------
-- 5. Reservations and availability
-- ---------------------------------------------------------------------------

CREATE TABLE reservations (
    id                  BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    confirmation_number VARCHAR(20)  NOT NULL,        -- HMS-YYYYMMDD-NNNN
    guest_id            BIGINT UNSIGNED NOT NULL,
    check_in_date       DATE NOT NULL,
    check_out_date      DATE NOT NULL,
    status              ENUM('PENDING','CONFIRMED','CHECKED_IN','CHECKED_OUT','CANCELLED','NO_SHOW')
                        NOT NULL DEFAULT 'CONFIRMED',
    adults              TINYINT UNSIGNED NOT NULL DEFAULT 1,
    children            TINYINT UNSIGNED NOT NULL DEFAULT 0,
    discount_type       ENUM('NONE','PERCENT','FIXED') NOT NULL DEFAULT 'NONE',
    discount_value      DECIMAL(12,2) NOT NULL DEFAULT 0,
    discount_amount     DECIMAL(12,2) NOT NULL DEFAULT 0,  -- resolved amount, stored for reporting
    special_requests    VARCHAR(500),
    cancellation_reason VARCHAR(255),
    created_by          BIGINT UNSIGNED,
    created_at          DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at          DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT uq_reservations_confirmation UNIQUE (confirmation_number),
    CONSTRAINT fk_reservations_guest FOREIGN KEY (guest_id)   REFERENCES guests (id),
    CONSTRAINT fk_reservations_user  FOREIGN KEY (created_by) REFERENCES users (id) ON DELETE SET NULL,
    CONSTRAINT ck_reservations_dates    CHECK (check_out_date > check_in_date),
    CONSTRAINT ck_reservations_discount CHECK (discount_value >= 0 AND discount_amount >= 0),
    CONSTRAINT ck_reservations_percent  CHECK (discount_type <> 'PERCENT' OR discount_value <= 100),
    CONSTRAINT ck_reservations_guests   CHECK (adults >= 1)
) ENGINE = InnoDB;

CREATE INDEX idx_reservations_status_dates ON reservations (status, check_in_date, check_out_date);
CREATE INDEX idx_reservations_guest        ON reservations (guest_id);

CREATE TABLE reservation_rooms (
    id             BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    reservation_id BIGINT UNSIGNED NOT NULL,
    room_id        BIGINT UNSIGNED NOT NULL,
    nightly_rate   DECIMAL(12,2) NOT NULL,            -- rate locked at booking time
    CONSTRAINT uq_reservation_rooms UNIQUE (reservation_id, room_id),
    CONSTRAINT fk_rr_reservation FOREIGN KEY (reservation_id) REFERENCES reservations (id) ON DELETE CASCADE,
    CONSTRAINT fk_rr_room        FOREIGN KEY (room_id)        REFERENCES rooms (id),
    CONSTRAINT ck_rr_rate CHECK (nightly_rate >= 0)
) ENGINE = InnoDB;

CREATE INDEX idx_rr_room ON reservation_rooms (room_id);

-- One row per room per night that is held. The primary key is the booking
-- backstop (ADR-0002): two active stays can never share the same room-night,
-- even if application code skips the FOR UPDATE lock.
CREATE TABLE room_nights (
    room_id        BIGINT UNSIGNED NOT NULL,
    stay_date      DATE            NOT NULL,
    reservation_id BIGINT UNSIGNED NOT NULL,
    PRIMARY KEY (room_id, stay_date),
    CONSTRAINT fk_rn_room        FOREIGN KEY (room_id)        REFERENCES rooms (id),
    CONSTRAINT fk_rn_reservation FOREIGN KEY (reservation_id) REFERENCES reservations (id)
) ENGINE = InnoDB;

CREATE INDEX idx_room_nights_reservation ON room_nights (reservation_id);
CREATE INDEX idx_room_nights_date        ON room_nights (stay_date);

CREATE TABLE check_ins (
    id             BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    reservation_id BIGINT UNSIGNED NOT NULL,
    checked_in_at  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    checked_in_by  BIGINT UNSIGNED,
    id_verified    TINYINT(1) NOT NULL DEFAULT 0,
    notes          VARCHAR(255),
    CONSTRAINT uq_check_ins_reservation UNIQUE (reservation_id),
    CONSTRAINT fk_check_ins_reservation FOREIGN KEY (reservation_id) REFERENCES reservations (id),
    CONSTRAINT fk_check_ins_user        FOREIGN KEY (checked_in_by)  REFERENCES users (id) ON DELETE SET NULL,
    CONSTRAINT ck_check_ins_verified CHECK (id_verified = 1)   -- a check-in requires verified ID (FR-06)
) ENGINE = InnoDB;

-- ---------------------------------------------------------------------------
-- 6. Restaurant (created before invoices, because invoice items reference orders)
-- ---------------------------------------------------------------------------

CREATE TABLE menu_categories (
    id         BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    name       VARCHAR(60) NOT NULL,
    sort_order INT NOT NULL DEFAULT 0,
    CONSTRAINT uq_menu_categories_name UNIQUE (name)
) ENGINE = InnoDB;

CREATE TABLE menu_items (
    id          BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    category_id BIGINT UNSIGNED NOT NULL,
    name        VARCHAR(100) NOT NULL,
    price       DECIMAL(12,2) NOT NULL,
    available   TINYINT(1) NOT NULL DEFAULT 1,
    CONSTRAINT uq_menu_items_category_name UNIQUE (category_id, name),
    CONSTRAINT fk_menu_items_category FOREIGN KEY (category_id) REFERENCES menu_categories (id),
    CONSTRAINT ck_menu_items_price CHECK (price >= 0)
) ENGINE = InnoDB;

CREATE TABLE restaurant_orders (
    id               BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    order_number     VARCHAR(20) NOT NULL,
    room_id          BIGINT UNSIGNED,                  -- room service
    reservation_id   BIGINT UNSIGNED,                  -- guest in house
    table_label      VARCHAR(20),                      -- restaurant table
    status           ENUM('PLACED','PREPARING','SERVED','CANCELLED') NOT NULL DEFAULT 'PLACED',
    total_amount     DECIMAL(12,2) NOT NULL DEFAULT 0,
    posted_to_invoice TINYINT(1) NOT NULL DEFAULT 0,
    placed_by        BIGINT UNSIGNED,
    placed_at        DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    served_at        DATETIME,
    CONSTRAINT uq_restaurant_orders_number UNIQUE (order_number),
    CONSTRAINT fk_ro_room        FOREIGN KEY (room_id)        REFERENCES rooms (id),
    CONSTRAINT fk_ro_reservation FOREIGN KEY (reservation_id) REFERENCES reservations (id),
    CONSTRAINT fk_ro_user        FOREIGN KEY (placed_by)      REFERENCES users (id) ON DELETE SET NULL,
    CONSTRAINT ck_ro_destination CHECK (room_id IS NOT NULL OR table_label IS NOT NULL),
    CONSTRAINT ck_ro_total       CHECK (total_amount >= 0),
    CONSTRAINT ck_ro_posted      CHECK (posted_to_invoice IN (0, 1))
) ENGINE = InnoDB;

CREATE INDEX idx_ro_status ON restaurant_orders (status, placed_at);
CREATE INDEX idx_ro_room   ON restaurant_orders (room_id, posted_to_invoice);

CREATE TABLE restaurant_order_items (
    id                 BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    order_id           BIGINT UNSIGNED NOT NULL,
    menu_item_id       BIGINT UNSIGNED NOT NULL,
    item_name_snapshot VARCHAR(100) NOT NULL,         -- name and price frozen at order time
    quantity           INT UNSIGNED NOT NULL,
    unit_price         DECIMAL(12,2) NOT NULL,
    line_total         DECIMAL(12,2) NOT NULL,
    CONSTRAINT fk_roi_order     FOREIGN KEY (order_id)     REFERENCES restaurant_orders (id) ON DELETE CASCADE,
    CONSTRAINT fk_roi_menu_item FOREIGN KEY (menu_item_id) REFERENCES menu_items (id),
    CONSTRAINT ck_roi_quantity CHECK (quantity >= 1),
    CONSTRAINT ck_roi_amounts  CHECK (unit_price >= 0 AND line_total >= 0)
) ENGINE = InnoDB;

-- ---------------------------------------------------------------------------
-- 7. Billing: invoices, items, payments, refunds, check-out
-- ---------------------------------------------------------------------------

CREATE TABLE invoices (
    id             BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    invoice_number VARCHAR(30)  NOT NULL,
    reservation_id BIGINT UNSIGNED,                    -- NULL for walk-in restaurant bills
    guest_id       BIGINT UNSIGNED,
    status         ENUM('OPEN','PARTIALLY_PAID','PAID','VOID') NOT NULL DEFAULT 'OPEN',
    subtotal       DECIMAL(12,2) NOT NULL DEFAULT 0,
    tax_rate       DECIMAL(5,2)  NOT NULL DEFAULT 0,   -- percent, copied from settings at issue time
    tax_amount     DECIMAL(12,2) NOT NULL DEFAULT 0,
    discount_amount DECIMAL(12,2) NOT NULL DEFAULT 0,
    total_amount   DECIMAL(12,2) NOT NULL DEFAULT 0,
    paid_amount    DECIMAL(12,2) NOT NULL DEFAULT 0,   -- net of refunds
    balance_due    DECIMAL(12,2) NOT NULL DEFAULT 0,   -- stored aggregate (ADR-0005)
    issued_at      DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by     BIGINT UNSIGNED,
    CONSTRAINT uq_invoices_number UNIQUE (invoice_number),
    CONSTRAINT fk_invoices_reservation FOREIGN KEY (reservation_id) REFERENCES reservations (id),
    CONSTRAINT fk_invoices_guest       FOREIGN KEY (guest_id)       REFERENCES guests (id),
    CONSTRAINT fk_invoices_user        FOREIGN KEY (created_by)     REFERENCES users (id) ON DELETE SET NULL,
    CONSTRAINT ck_invoices_amounts CHECK (subtotal >= 0 AND tax_amount >= 0 AND discount_amount >= 0
                                          AND total_amount >= 0 AND paid_amount >= 0),
    CONSTRAINT ck_invoices_balance CHECK (balance_due >= 0),
    CONSTRAINT ck_invoices_tax     CHECK (tax_rate BETWEEN 0 AND 100)
) ENGINE = InnoDB;

CREATE INDEX idx_invoices_status       ON invoices (status);
CREATE INDEX idx_invoices_guest_status ON invoices (guest_id, status);
CREATE INDEX idx_invoices_reservation  ON invoices (reservation_id);

CREATE TABLE invoice_items (
    id                   BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    invoice_id           BIGINT UNSIGNED NOT NULL,
    item_type            ENUM('ROOM','SERVICE','RESTAURANT','ADJUSTMENT') NOT NULL,
    description          VARCHAR(255) NOT NULL,
    room_id              BIGINT UNSIGNED,
    restaurant_order_id  BIGINT UNSIGNED,
    quantity             INT NOT NULL DEFAULT 1,
    unit_price           DECIMAL(12,2) NOT NULL,
    line_total           DECIMAL(12,2) NOT NULL,
    CONSTRAINT uq_invoice_items_order UNIQUE (restaurant_order_id),   -- an order posts to a bill once
    CONSTRAINT fk_ii_invoice FOREIGN KEY (invoice_id)          REFERENCES invoices (id) ON DELETE CASCADE,
    CONSTRAINT fk_ii_room    FOREIGN KEY (room_id)             REFERENCES rooms (id),
    CONSTRAINT fk_ii_order   FOREIGN KEY (restaurant_order_id) REFERENCES restaurant_orders (id),
    CONSTRAINT ck_ii_quantity CHECK (quantity >= 1)
) ENGINE = InnoDB;

CREATE INDEX idx_ii_invoice ON invoice_items (invoice_id);

CREATE TABLE payments (
    id          BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    invoice_id  BIGINT UNSIGNED NOT NULL,
    amount      DECIMAL(12,2) NOT NULL,
    method      ENUM('CASH','CARD','BANK_TRANSFER','MOBILE_FINANCIAL') NOT NULL,
    reference   VARCHAR(100),
    status      ENUM('COMPLETED','FAILED') NOT NULL DEFAULT 'COMPLETED',
    paid_at     DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    received_by BIGINT UNSIGNED,
    CONSTRAINT fk_payments_invoice FOREIGN KEY (invoice_id)  REFERENCES invoices (id),
    CONSTRAINT fk_payments_user    FOREIGN KEY (received_by) REFERENCES users (id) ON DELETE SET NULL,
    CONSTRAINT ck_payments_amount CHECK (amount > 0)
) ENGINE = InnoDB;

CREATE INDEX idx_payments_invoice ON payments (invoice_id);
CREATE INDEX idx_payments_paid_at ON payments (paid_at);

CREATE TABLE refunds (
    id           BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    payment_id   BIGINT UNSIGNED NOT NULL,
    invoice_id   BIGINT UNSIGNED NOT NULL,
    amount       DECIMAL(12,2) NOT NULL,
    reason       VARCHAR(255) NOT NULL,
    refunded_at  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    processed_by BIGINT UNSIGNED,
    CONSTRAINT fk_refunds_payment FOREIGN KEY (payment_id)   REFERENCES payments (id),
    CONSTRAINT fk_refunds_invoice FOREIGN KEY (invoice_id)   REFERENCES invoices (id),
    CONSTRAINT fk_refunds_user    FOREIGN KEY (processed_by) REFERENCES users (id) ON DELETE SET NULL,
    CONSTRAINT ck_refunds_amount CHECK (amount > 0)
) ENGINE = InnoDB;

CREATE INDEX idx_refunds_payment ON refunds (payment_id);

CREATE TABLE check_outs (
    id              BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    reservation_id  BIGINT UNSIGNED NOT NULL,
    invoice_id      BIGINT UNSIGNED NOT NULL,
    checked_out_at  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    checked_out_by  BIGINT UNSIGNED,
    CONSTRAINT uq_check_outs_reservation UNIQUE (reservation_id),
    CONSTRAINT uq_check_outs_invoice     UNIQUE (invoice_id),
    CONSTRAINT fk_check_outs_reservation FOREIGN KEY (reservation_id) REFERENCES reservations (id),
    CONSTRAINT fk_check_outs_invoice     FOREIGN KEY (invoice_id)     REFERENCES invoices (id),
    CONSTRAINT fk_check_outs_user        FOREIGN KEY (checked_out_by) REFERENCES users (id) ON DELETE SET NULL
) ENGINE = InnoDB;

-- ---------------------------------------------------------------------------
-- 8. Housekeeping and maintenance
-- ---------------------------------------------------------------------------

CREATE TABLE housekeeping_tasks (
    id                    BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    room_id               BIGINT UNSIGNED NOT NULL,
    assigned_employee_id  BIGINT UNSIGNED,
    task_type             ENUM('CLEANING','INSPECTION','TURNDOWN') NOT NULL DEFAULT 'CLEANING',
    status                ENUM('PENDING','IN_PROGRESS','DONE','CANCELLED') NOT NULL DEFAULT 'PENDING',
    scheduled_date        DATE NOT NULL,
    started_at            DATETIME,
    completed_at          DATETIME,
    notes                 VARCHAR(255),
    created_by            BIGINT UNSIGNED,
    created_at            DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_hk_room     FOREIGN KEY (room_id)              REFERENCES rooms (id),
    CONSTRAINT fk_hk_employee FOREIGN KEY (assigned_employee_id) REFERENCES employees (id) ON DELETE SET NULL,
    CONSTRAINT fk_hk_user     FOREIGN KEY (created_by)           REFERENCES users (id) ON DELETE SET NULL,
    CONSTRAINT ck_hk_completed CHECK (status <> 'DONE' OR completed_at IS NOT NULL)
) ENGINE = InnoDB;

CREATE INDEX idx_hk_status_date ON housekeeping_tasks (status, scheduled_date);
CREATE INDEX idx_hk_employee    ON housekeeping_tasks (assigned_employee_id, status);
CREATE INDEX idx_hk_room        ON housekeeping_tasks (room_id, status);

CREATE TABLE maintenance_requests (
    id          BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    room_id     BIGINT UNSIGNED NOT NULL,
    reported_by BIGINT UNSIGNED,
    priority    ENUM('LOW','MEDIUM','HIGH','URGENT') NOT NULL DEFAULT 'MEDIUM',
    description VARCHAR(500) NOT NULL,
    status      ENUM('OPEN','IN_PROGRESS','RESOLVED') NOT NULL DEFAULT 'OPEN',
    created_at  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    resolved_at DATETIME,
    CONSTRAINT fk_mr_room FOREIGN KEY (room_id)     REFERENCES rooms (id),
    CONSTRAINT fk_mr_user FOREIGN KEY (reported_by) REFERENCES users (id) ON DELETE SET NULL,
    CONSTRAINT ck_mr_resolved CHECK (status <> 'RESOLVED' OR resolved_at IS NOT NULL)
) ENGINE = InnoDB;

CREATE INDEX idx_mr_room_status    ON maintenance_requests (room_id, status);
CREATE INDEX idx_mr_priority_status ON maintenance_requests (priority, status);

-- ---------------------------------------------------------------------------
-- 9. Inventory
-- ---------------------------------------------------------------------------

CREATE TABLE inventory_categories (
    id   BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    name VARCHAR(60) NOT NULL,
    CONSTRAINT uq_inventory_categories_name UNIQUE (name)
) ENGINE = InnoDB;

CREATE TABLE suppliers (
    id             BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    name           VARCHAR(120) NOT NULL,
    contact_person VARCHAR(120),
    phone          VARCHAR(20),
    email          VARCHAR(120),
    address        VARCHAR(255),
    active         TINYINT(1) NOT NULL DEFAULT 1,
    CONSTRAINT uq_suppliers_name UNIQUE (name)
) ENGINE = InnoDB;

CREATE TABLE inventory_items (
    id                BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    sku               VARCHAR(30) NOT NULL,
    name              VARCHAR(120) NOT NULL,
    category_id       BIGINT UNSIGNED NOT NULL,
    unit              VARCHAR(20) NOT NULL,
    quantity_on_hand  INT NOT NULL DEFAULT 0,
    reorder_level     INT NOT NULL DEFAULT 0,
    unit_cost         DECIMAL(12,2) NOT NULL DEFAULT 0,
    supplier_id       BIGINT UNSIGNED,
    CONSTRAINT uq_inventory_items_sku UNIQUE (sku),
    CONSTRAINT fk_inv_category FOREIGN KEY (category_id) REFERENCES inventory_categories (id),
    CONSTRAINT fk_inv_supplier FOREIGN KEY (supplier_id) REFERENCES suppliers (id) ON DELETE SET NULL,
    CONSTRAINT ck_inv_quantity CHECK (quantity_on_hand >= 0),   -- stock can never go negative
    CONSTRAINT ck_inv_reorder  CHECK (reorder_level >= 0),
    CONSTRAINT ck_inv_cost     CHECK (unit_cost >= 0)
) ENGINE = InnoDB;

CREATE INDEX idx_inv_category ON inventory_items (category_id);

CREATE TABLE stock_transactions (
    id          BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    item_id     BIGINT UNSIGNED NOT NULL,
    txn_type    ENUM('STOCK_IN','STOCK_OUT') NOT NULL,
    quantity    INT NOT NULL,
    supplier_id BIGINT UNSIGNED,
    reference   VARCHAR(100),
    created_by  BIGINT UNSIGNED,
    created_at  DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_st_item     FOREIGN KEY (item_id)     REFERENCES inventory_items (id),
    CONSTRAINT fk_st_supplier FOREIGN KEY (supplier_id) REFERENCES suppliers (id) ON DELETE SET NULL,
    CONSTRAINT fk_st_user     FOREIGN KEY (created_by)  REFERENCES users (id)     ON DELETE SET NULL,
    CONSTRAINT ck_st_quantity CHECK (quantity > 0)       -- direction is carried by txn_type
) ENGINE = InnoDB;

CREATE INDEX idx_st_item_time ON stock_transactions (item_id, created_at);

-- ---------------------------------------------------------------------------
-- 10. Finance, audit, notifications, settings
-- ---------------------------------------------------------------------------

CREATE TABLE expenses (
    id           BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    category     VARCHAR(60)  NOT NULL,
    description  VARCHAR(255) NOT NULL,
    amount       DECIMAL(12,2) NOT NULL,
    expense_date DATE NOT NULL,
    recorded_by  BIGINT UNSIGNED,
    created_at   DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_expenses_user FOREIGN KEY (recorded_by) REFERENCES users (id) ON DELETE SET NULL,
    CONSTRAINT ck_expenses_amount CHECK (amount > 0)
) ENGINE = InnoDB;

CREATE INDEX idx_expenses_date ON expenses (expense_date);

CREATE TABLE audit_logs (
    id                BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    user_id           BIGINT UNSIGNED,
    username_snapshot VARCHAR(50) NOT NULL,           -- kept even if the user is later deleted
    action            VARCHAR(60)  NOT NULL,
    entity_type       VARCHAR(60),
    entity_id         BIGINT UNSIGNED,
    detail            VARCHAR(1000),
    created_at        DATETIME(3) NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
    CONSTRAINT fk_audit_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE SET NULL
) ENGINE = InnoDB;

CREATE INDEX idx_audit_created ON audit_logs (created_at);
CREATE INDEX idx_audit_entity  ON audit_logs (entity_type, entity_id);
CREATE INDEX idx_audit_user    ON audit_logs (user_id, created_at);

-- Audit rows are append-only: they cannot be changed or removed by the application.
DELIMITER $$
CREATE TRIGGER trg_audit_logs_no_update
BEFORE UPDATE ON audit_logs
FOR EACH ROW
BEGIN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'audit_logs is append-only';
END$$

CREATE TRIGGER trg_audit_logs_no_delete
BEFORE DELETE ON audit_logs
FOR EACH ROW
BEGIN
    SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT = 'audit_logs is append-only';
END$$
DELIMITER ;

CREATE TABLE notifications (
    id         BIGINT UNSIGNED AUTO_INCREMENT PRIMARY KEY,
    user_id    BIGINT UNSIGNED,                       -- NULL = broadcast to all staff
    title      VARCHAR(120) NOT NULL,
    message    VARCHAR(500) NOT NULL,
    is_read    TINYINT(1) NOT NULL DEFAULT 0,
    created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_notifications_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE CASCADE,
    CONSTRAINT ck_notifications_read CHECK (is_read IN (0, 1))
) ENGINE = InnoDB;

CREATE INDEX idx_notifications_user_read ON notifications (user_id, is_read);

CREATE TABLE hotel_settings (
    setting_key   VARCHAR(60)  PRIMARY KEY,
    setting_value VARCHAR(255) NOT NULL,
    description   VARCHAR(255),
    updated_by    BIGINT UNSIGNED,
    updated_at    DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
    CONSTRAINT fk_settings_user FOREIGN KEY (updated_by) REFERENCES users (id) ON DELETE SET NULL
) ENGINE = InnoDB;
