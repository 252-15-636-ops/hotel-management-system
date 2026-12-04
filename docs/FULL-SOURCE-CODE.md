# Hotel Management System - complete source code

Desktop application (src), web application (hotel-web), database scripts and launchers. Files: 178.

## .gitignore

```
# Build output
target/
*.class

# IDE
.idea/
*.iml
.vscode/
.settings/
.project
.classpath
nbproject/

# Local secrets and config (never commit credentials)
db.properties
*.local.properties

# OS
Thumbs.db
.DS_Store

web/node_modules/
web/.env
hotel-web/config/
hotel-web/target/
```

## database/01_schema.sql

```sql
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
```

## database/02_reference_data.sql

```sql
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
```

## database/03_sample_data.sql

```sql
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
```

## database/04_verify.sql

```sql
-- ============================================================================
-- Verification queries. Run after 01, 02 and 03. Each check should return
-- the expected value shown in the comment. Used in the Phase 3 test report.
-- ============================================================================

USE hotel_management;

-- V-01 table count (expect 38)
SELECT COUNT(*) AS table_count
  FROM information_schema.tables
 WHERE table_schema = 'hotel_management' AND table_type = 'BASE TABLE';

-- V-02 rooms by status (expect AVAILABLE, OCCUPIED, RESERVED, CLEANING, MAINTENANCE present)
SELECT status, COUNT(*) AS rooms FROM rooms GROUP BY status ORDER BY status;

-- V-03 invoice arithmetic: subtotal + tax - discount = total, total - paid = balance (expect 0 rows)
SELECT invoice_number
  FROM invoices
 WHERE subtotal + tax_amount - discount_amount <> total_amount
    OR total_amount - paid_amount <> balance_due;

-- V-04 invoice paid_amount equals the sum of completed payments (expect 0 rows)
SELECT i.invoice_number, i.paid_amount, COALESCE(SUM(p.amount), 0) AS payments_total
  FROM invoices i
  LEFT JOIN payments p ON p.invoice_id = i.id AND p.status = 'COMPLETED'
 GROUP BY i.id, i.invoice_number, i.paid_amount
HAVING i.paid_amount <> COALESCE(SUM(p.amount), 0);

-- V-05 stock on hand equals stock in minus stock out (expect 0 rows)
SELECT i.sku, i.quantity_on_hand,
       SUM(CASE WHEN t.txn_type = 'STOCK_IN' THEN t.quantity ELSE -t.quantity END) AS computed
  FROM inventory_items i
  JOIN stock_transactions t ON t.item_id = i.id
 GROUP BY i.id, i.sku, i.quantity_on_hand
HAVING i.quantity_on_hand <> SUM(CASE WHEN t.txn_type = 'STOCK_IN' THEN t.quantity ELSE -t.quantity END);

-- V-06 no room has two active stays on the same night (expect 0 rows; the PK enforces this)
SELECT room_id, stay_date, COUNT(*) AS holders
  FROM room_nights
 GROUP BY room_id, stay_date
HAVING COUNT(*) > 1;

-- V-07 every room-night belongs to a reservation that holds that room (expect 0 rows)
SELECT rn.room_id, rn.stay_date, rn.reservation_id
  FROM room_nights rn
  LEFT JOIN reservation_rooms rr ON rr.reservation_id = rn.reservation_id AND rr.room_id = rn.room_id
 WHERE rr.id IS NULL;

-- V-08 cancelled reservations hold no room-nights (expect 0)
SELECT COUNT(*) AS cancelled_with_nights
  FROM room_nights rn JOIN reservations r ON r.id = rn.reservation_id
 WHERE r.status = 'CANCELLED';

-- V-09 audit log is append-only (expect error 1644 "audit_logs is append-only" on both)
-- UPDATE audit_logs SET action = 'TAMPER' WHERE id = 1;
-- DELETE FROM audit_logs WHERE id = 1;

-- V-10 room-night uniqueness backstop (expect ERROR 1062 Duplicate entry)
-- INSERT INTO room_nights (room_id, stay_date, reservation_id)
--   SELECT room_id, stay_date, 1 FROM room_nights LIMIT 1;
```

## database/04_web_extensions.sql

```sql
-- ============================================================================
-- Web extensions: customer accounts, hotel contact information.
-- Run once after 01, 02 and 03 (as the MySQL root user). Safe to re-run for the inserts.
-- ============================================================================

USE hotel_management;

-- Customer role for people who register on the website.
INSERT IGNORE INTO roles (code, name, description)
VALUES ('CUSTOMER', 'Customer', 'Registered guest who can search and book rooms online');

-- Link a guest profile to a customer login (optional; staff-created guests have no login).
ALTER TABLE guests
    ADD COLUMN user_id BIGINT UNSIGNED NULL,
    ADD CONSTRAINT uq_guests_user UNIQUE (user_id),
    ADD CONSTRAINT fk_guests_user FOREIGN KEY (user_id) REFERENCES users (id) ON DELETE SET NULL;

-- Hotel contact information shown on the website and editable by the administrator.
INSERT IGNORE INTO hotel_settings (setting_key, setting_value, description) VALUES
 ('hotel.address', 'Dhanmondi, Dhaka, Bangladesh', 'Hotel street address'),
 ('hotel.phone',   '+880 1700-000000',            'Hotel phone number'),
 ('hotel.email',   'info@samplehotel.local',      'Hotel email address');
```

## db.properties.example

```
# Copy this file to %USERPROFILE%\.hotel-management\db.properties and fill in real values.
# Never commit the real file. See database/README.md.
db.url=jdbc:mysql://localhost:3306/hotel_management?sslMode=REQUIRED&serverTimezone=UTC
db.user=hms_app
db.password=change-me
```

## hotel-web/pom.xml

```xml
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>

    <parent>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-parent</artifactId>
        <version>3.5.6</version>
        <relativePath/>
    </parent>

    <groupId>com.hotelmanagement</groupId>
    <artifactId>hotel-web</artifactId>
    <version>1.0.0</version>
    <name>Hotel Management Web</name>
    <description>Web version of the Hotel Management System: admin login and staff login (Spring Boot)</description>

    <properties>
        <java.version>25</java.version>
    </properties>

    <dependencies>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-web</artifactId>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-thymeleaf</artifactId>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-security</artifactId>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-jdbc</artifactId>
        </dependency>
        <dependency>
            <groupId>com.mysql</groupId>
            <artifactId>mysql-connector-j</artifactId>
            <scope>runtime</scope>
        </dependency>
        <dependency>
            <groupId>org.springframework.boot</groupId>
            <artifactId>spring-boot-starter-test</artifactId>
            <scope>test</scope>
        </dependency>
        <dependency>
            <groupId>org.springframework.security</groupId>
            <artifactId>spring-security-test</artifactId>
            <scope>test</scope>
        </dependency>
    </dependencies>

    <build>
        <plugins>
            <plugin>
                <groupId>org.springframework.boot</groupId>
                <artifactId>spring-boot-maven-plugin</artifactId>
            </plugin>
        </plugins>
    </build>
</project>
```

## hotel-web/src/main/java/com/hotelweb/config/SecurityConfig.java

```java
package com.hotelweb.config;

import com.hotelweb.security.PortalSuccessHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Two sign-in areas:
 *  - Administrator: /admin-login and /admin/**     (role ADMIN)
 *  - Customer:      /user-login, /user-register and /user/**  (role CUSTOMER)
 *  - Everything else (home page, styles) is public.
 * Passwords use BCrypt, the same hashes the desktop application stores.
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }

    @Bean
    @Order(1)
    SecurityFilterChain adminChain(HttpSecurity http) throws Exception {
        http.securityMatcher("/admin-login", "/admin", "/admin/**")
            .authorizeHttpRequests(a -> a
                .requestMatchers("/admin-login").permitAll()
                .anyRequest().hasRole("ADMIN"))
            .formLogin(f -> f
                .loginPage("/admin-login")
                .loginProcessingUrl("/admin-login")
                .successHandler(new PortalSuccessHandler("ADMIN", "/admin", "/admin-login?wrongportal"))
                .failureUrl("/admin-login?error")
                .permitAll())
            .logout(l -> l
                .logoutUrl("/admin/logout")
                .logoutSuccessUrl("/")
                .invalidateHttpSession(true)
                .deleteCookies("JSESSIONID"));
        return http.build();
    }

    @Bean
    @Order(2)
    SecurityFilterChain customerChain(HttpSecurity http) throws Exception {
        http.securityMatcher("/user-login", "/user-register", "/user", "/user/**")
            .authorizeHttpRequests(a -> a
                .requestMatchers("/user-login", "/user-register").permitAll()
                .anyRequest().hasRole("CUSTOMER"))
            .formLogin(f -> f
                .loginPage("/user-login")
                .loginProcessingUrl("/user-login")
                .successHandler(new PortalSuccessHandler("CUSTOMER", "/user", "/user-login?wrongportal"))
                .failureUrl("/user-login?error")
                .permitAll())
            .logout(l -> l
                .logoutUrl("/user/logout")
                .logoutSuccessUrl("/")
                .invalidateHttpSession(true)
                .deleteCookies("JSESSIONID"));
        return http.build();
    }

    @Bean
    @Order(3)
    SecurityFilterChain publicChain(HttpSecurity http) throws Exception {
        http.authorizeHttpRequests(a -> a.anyRequest().permitAll());
        return http.build();
    }
}
```

## hotel-web/src/main/java/com/hotelweb/HotelWebApplication.java

```java
package com.hotelweb;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class HotelWebApplication {

    public static void main(String[] args) {
        SpringApplication.run(HotelWebApplication.class, args);
    }
}
```

## hotel-web/src/main/java/com/hotelweb/security/DbUserDetailsService.java

```java
package com.hotelweb.security;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

/**
 * Loads a staff user from the hotel database (the same users and roles the desktop app uses).
 * A locked account (locked_until in the future) and an inactive account are reported to Spring Security.
 */
@Service
public class DbUserDetailsService implements UserDetailsService {

    private final JdbcTemplate jdbc;

    public DbUserDetailsService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        var rows = jdbc.query("""
                SELECT u.username, u.password_hash, u.active, u.locked_until, r.code
                  FROM users u JOIN roles r ON r.id = u.role_id
                 WHERE u.username = ?
                """, (rs, n) -> new Row(
                    rs.getString("username"),
                    rs.getString("password_hash"),
                    rs.getBoolean("active"),
                    rs.getTimestamp("locked_until") == null ? null : rs.getTimestamp("locked_until").toLocalDateTime(),
                    rs.getString("code")), username);

        if (rows.isEmpty()) {
            throw new UsernameNotFoundException("Unknown user");
        }
        Row row = rows.get(0);
        boolean locked = row.lockedUntil() != null && row.lockedUntil().isAfter(LocalDateTime.now());
        return User.withUsername(row.username())
                .password(row.passwordHash())
                .authorities("ROLE_" + row.role())
                .accountLocked(locked)
                .disabled(!row.active())
                .build();
    }

    private record Row(String username, String passwordHash, boolean active, LocalDateTime lockedUntil, String role) {
    }
}
```

## hotel-web/src/main/java/com/hotelweb/security/LoginAuditListener.java

```java
package com.hotelweb.security;

import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.event.AuthenticationFailureBadCredentialsEvent;
import org.springframework.security.authentication.event.AuthenticationSuccessEvent;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * Lockout and audit for sign-ins, as in the desktop app:
 * 5 wrong passwords lock the account for 15 minutes; a successful sign-in clears the count.
 * Every sign-in attempt is written to the audit_logs table.
 */
@Component
public class LoginAuditListener {

    static final int MAX_FAILED_ATTEMPTS = 5;
    static final int LOCK_MINUTES = 15;

    private final JdbcTemplate jdbc;

    public LoginAuditListener(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @EventListener
    public void onBadCredentials(AuthenticationFailureBadCredentialsEvent event) {
        String username = event.getAuthentication().getName();
        Long userId = userId(username);
        if (userId == null) {
            audit(null, username, "LOGIN_FAILED", "Unknown username on the web login");
            return;
        }
        int attempts = jdbc.queryForObject("SELECT failed_attempts FROM users WHERE id = ?", Integer.class, userId) + 1;
        if (attempts >= MAX_FAILED_ATTEMPTS) {
            jdbc.update("UPDATE users SET failed_attempts = 0, locked_until = ? WHERE id = ?",
                    LocalDateTime.now().plusMinutes(LOCK_MINUTES), userId);
        } else {
            jdbc.update("UPDATE users SET failed_attempts = ? WHERE id = ?", attempts, userId);
        }
        audit(userId, username, "LOGIN_FAILED", "Wrong password on the web login (attempt " + attempts + ")");
    }

    @EventListener
    public void onSuccess(AuthenticationSuccessEvent event) {
        String username = event.getAuthentication().getName();
        Long userId = userId(username);
        if (userId == null) {
            return;
        }
        jdbc.update("UPDATE users SET failed_attempts = 0, locked_until = NULL, last_login_at = ? WHERE id = ?",
                LocalDateTime.now(), userId);
        audit(userId, username, "LOGIN_SUCCESS", "Signed in on the web");
    }

    private Long userId(String username) {
        var ids = jdbc.queryForList("SELECT id FROM users WHERE username = ?", Long.class, username);
        return ids.isEmpty() ? null : ids.get(0);
    }

    private void audit(Long userId, String username, String action, String detail) {
        jdbc.update("INSERT INTO audit_logs (user_id, username_snapshot, action, entity_type, entity_id, detail) VALUES (?, ?, ?, 'USER', ?, ?)",
                userId, username, action, userId, detail);
    }
}
```

## hotel-web/src/main/java/com/hotelweb/security/PortalSuccessHandler.java

```java
package com.hotelweb.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;

import java.io.IOException;

/**
 * After sign-in, sends the user to the right home page. A user who signs in through the wrong
 * portal (an administrator on the customer login, or a customer on the admin login) is signed out again.
 */
public class PortalSuccessHandler implements AuthenticationSuccessHandler {

    private final String requiredRole;
    private final String successPath;
    private final String wrongPortalPath;

    public PortalSuccessHandler(String requiredRole, String successPath, String wrongPortalPath) {
        this.requiredRole = requiredRole;
        this.successPath = successPath;
        this.wrongPortalPath = wrongPortalPath;
    }

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response,
                                        Authentication authentication) throws IOException {
        boolean allowed = authentication.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_" + requiredRole));
        if (!allowed) {
            SecurityContextHolder.clearContext();
            request.getSession().invalidate();
            response.sendRedirect(wrongPortalPath);
            return;
        }
        response.sendRedirect(successPath);
    }
}
```

## hotel-web/src/main/java/com/hotelweb/service/AdminService.java

```java
package com.hotelweb.service;

import com.hotelweb.service.CustomerService.BookingException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/** Administrator operations: rooms, reservations, users, payments, hotel information and account. */
@Service
public class AdminService {

    private final JdbcTemplate jdbc;
    private final PasswordEncoder encoder;

    public AdminService(JdbcTemplate jdbc, PasswordEncoder encoder) {
        this.jdbc = jdbc;
        this.encoder = encoder;
    }

    public long userIdFor(String username) {
        return jdbc.queryForObject("SELECT id FROM users WHERE username = ?", Long.class, username);
    }

    // ---- dashboard ----------------------------------------------------------------------

    public Map<String, Object> dashboard() {
        return jdbc.queryForMap("""
                SELECT
                  (SELECT COUNT(*) FROM rooms WHERE active = 1) AS total_rooms,
                  (SELECT COUNT(*) FROM rooms WHERE active = 1 AND status = 'AVAILABLE') AS available_rooms,
                  (SELECT COUNT(*) FROM rooms WHERE active = 1 AND status IN ('OCCUPIED','RESERVED')) AS booked_rooms,
                  (SELECT COUNT(*) FROM reservations) AS total_reservations,
                  (SELECT COUNT(*) FROM users u JOIN roles r ON r.id = u.role_id WHERE r.code = 'CUSTOMER') AS registered_customers,
                  (SELECT COALESCE(SUM(amount), 0) FROM payments WHERE status = 'COMPLETED') AS total_revenue
                """);
    }

    // ---- rooms --------------------------------------------------------------------------

    public List<Map<String, Object>> rooms() {
        return jdbc.queryForList("""
                SELECT r.id, r.room_number, r.floor, rt.code AS type_code, rt.name AS category, r.capacity,
                       r.bed_configuration, r.price_per_night, r.status, r.active, r.description
                  FROM rooms r JOIN room_types rt ON rt.id = r.room_type_id
                 ORDER BY r.room_number
                """);
    }

    public Map<String, Object> room(long id) {
        return jdbc.queryForMap("""
                SELECT r.id, r.room_number, r.floor, rt.code AS type_code, r.capacity, r.bed_configuration,
                       r.price_per_night, r.status, r.active, r.description
                  FROM rooms r JOIN room_types rt ON rt.id = r.room_type_id WHERE r.id = ?
                """, id);
    }

    @Transactional
    public void addRoom(String number, String typeCode, int floor, int capacity, BigDecimal price, String bed, String description) {
        if (!number.matches("\\d{3,4}")) {
            throw new BookingException("Room number must be 3 or 4 digits");
        }
        if (price == null || price.signum() < 0) {
            throw new BookingException("Price must be zero or more");
        }
        Long exists = jdbc.queryForObject("SELECT COUNT(*) FROM rooms WHERE room_number = ?", Long.class, number);
        if (exists != null && exists > 0) {
            throw new BookingException("Room " + number + " already exists");
        }
        Long typeId = jdbc.queryForObject("SELECT id FROM room_types WHERE code = ?", Long.class, typeCode);
        jdbc.update("""
                INSERT INTO rooms (room_number, floor, room_type_id, capacity, bed_configuration, price_per_night, status, active, description)
                VALUES (?, ?, ?, ?, ?, ?, 'AVAILABLE', 1, ?)
                """, number, floor, typeId, capacity, blankToNull(bed), price, blankToNull(description));
    }

    @Transactional
    public void updateRoom(long id, int capacity, BigDecimal price, String bed, String description) {
        if (price == null || price.signum() < 0) {
            throw new BookingException("Price must be zero or more");
        }
        jdbc.update("UPDATE rooms SET capacity = ?, price_per_night = ?, bed_configuration = ?, description = ? WHERE id = ?",
                capacity, price, blankToNull(bed), blankToNull(description), id);
    }

    /** Changes availability: AVAILABLE or MAINTENANCE. A room with a stay tonight or later cannot be changed. */
    @Transactional
    public void setRoomAvailability(long id, String status) {
        if (!status.equals("AVAILABLE") && !status.equals("MAINTENANCE")) {
            throw new BookingException("Choose Available or Maintenance");
        }
        String current = (String) jdbc.queryForObject("SELECT status FROM rooms WHERE id = ?", String.class, id);
        if ("OCCUPIED".equals(current) || "RESERVED".equals(current)) {
            throw new BookingException("This room is " + current.toLowerCase() + " and cannot be changed now");
        }
        jdbc.update("UPDATE rooms SET status = ? WHERE id = ?", status, id);
    }

    /** Deletes a room by deactivating it. Rooms with bookings keep their history, so they are never removed from the database. */
    @Transactional
    public void deleteRoom(long id) {
        Long future = jdbc.queryForObject(
            "SELECT COUNT(*) FROM room_nights WHERE room_id = ? AND stay_date >= CURDATE()", Long.class, id);
        if (future != null && future > 0) {
            throw new BookingException("This room has future bookings and cannot be deleted");
        }
        jdbc.update("UPDATE rooms SET active = 0 WHERE id = ?", id);
    }

    // ---- reservations ----------------------------------------------------------------------

    public List<Map<String, Object>> reservations(String status) {
        return jdbc.queryForList("""
                SELECT r.id, r.confirmation_number, g.full_name AS guest, r.check_in_date, r.check_out_date, r.status,
                       (SELECT GROUP_CONCAT(rm.room_number ORDER BY rm.room_number SEPARATOR ', ')
                          FROM reservation_rooms rr JOIN rooms rm ON rm.id = rr.room_id WHERE rr.reservation_id = r.id) AS rooms
                  FROM reservations r JOIN guests g ON g.id = r.guest_id
                 WHERE (? IS NULL OR r.status = ?)
                 ORDER BY r.created_at DESC, r.id DESC LIMIT 300
                """, status, status);
    }

    public Map<String, Object> reservation(long id) {
        return jdbc.queryForMap("""
                SELECT r.id, r.confirmation_number, r.check_in_date, r.check_out_date, r.status, r.adults,
                       r.cancellation_reason, g.full_name AS guest, g.phone, g.email
                  FROM reservations r JOIN guests g ON g.id = r.guest_id WHERE r.id = ?
                """, id);
    }

    public List<Map<String, Object>> reservationRooms(long id) {
        return jdbc.queryForList("""
                SELECT rm.room_number, rr.nightly_rate FROM reservation_rooms rr
                  JOIN rooms rm ON rm.id = rr.room_id WHERE rr.reservation_id = ? ORDER BY rm.room_number
                """, id);
    }

    /** Moves a booking to a new status, following the same rules as the desktop app. */
    @Transactional
    public void setReservationStatus(long id, String next, String reason) {
        String current = (String) jdbc.queryForObject("SELECT status FROM reservations WHERE id = ?", String.class, id);
        boolean allowed = switch (current) {
            case "PENDING" -> next.equals("CONFIRMED") || next.equals("CANCELLED");
            case "CONFIRMED" -> next.equals("CHECKED_IN") || next.equals("CANCELLED") || next.equals("NO_SHOW");
            case "CHECKED_IN" -> next.equals("CHECKED_OUT");
            default -> false;
        };
        if (!allowed) {
            throw new BookingException("A booking cannot move from " + current + " to " + next);
        }
        jdbc.update("UPDATE reservations SET status = ?, cancellation_reason = ? WHERE id = ?",
                next, next.equals("CANCELLED") ? blankToNull(reason) : null, id);
        if (next.equals("CANCELLED") || next.equals("NO_SHOW")) {
            jdbc.update("DELETE FROM room_nights WHERE reservation_id = ?", id);
        }
    }

    // ---- users ------------------------------------------------------------------------------

    public List<Map<String, Object>> users(String search) {
        String like = search == null || search.isBlank() ? null : "%" + search.trim() + "%";
        return jdbc.queryForList("""
                SELECT u.id, u.username, u.full_name, u.email, r.name AS role, u.active, u.last_login_at, u.created_at
                  FROM users u JOIN roles r ON r.id = u.role_id
                 WHERE (? IS NULL OR u.username LIKE ? OR u.full_name LIKE ? OR u.email LIKE ?)
                 ORDER BY u.created_at DESC, u.id DESC
                """, like, like, like, like);
    }

    public Map<String, Object> user(long id) {
        return jdbc.queryForMap("""
                SELECT u.id, u.username, u.full_name, u.email, r.name AS role, u.active, u.last_login_at, u.created_at
                  FROM users u JOIN roles r ON r.id = u.role_id WHERE u.id = ?
                """, id);
    }

    @Transactional
    public void setUserActive(long adminId, long userId, boolean active) {
        if (adminId == userId && !active) {
            throw new BookingException("You cannot block your own account");
        }
        jdbc.update("UPDATE users SET active = ?, failed_attempts = 0, locked_until = NULL WHERE id = ?", active, userId);
    }

    // ---- payments ---------------------------------------------------------------------------

    public List<Map<String, Object>> payments() {
        return jdbc.queryForList("""
                SELECT p.id, p.paid_at, p.amount, p.method, p.reference, p.status, i.invoice_number,
                       r.confirmation_number, g.full_name AS guest
                  FROM payments p
                  JOIN invoices i ON i.id = p.invoice_id
                  LEFT JOIN reservations r ON r.id = i.reservation_id
                  LEFT JOIN guests g ON g.id = i.guest_id OR g.id = r.guest_id
                 ORDER BY p.paid_at DESC, p.id DESC LIMIT 300
                """);
    }

    public BigDecimal totalRevenue() {
        return (BigDecimal) jdbc.queryForObject("SELECT COALESCE(SUM(amount), 0) FROM payments WHERE status = 'COMPLETED'", BigDecimal.class);
    }

    // ---- hotel information ------------------------------------------------------------------

    public Map<String, String> hotelInfo() {
        Map<String, String> info = new java.util.LinkedHashMap<>();
        for (String key : List.of("hotel.name", "hotel.address", "hotel.phone", "hotel.email", "billing.tax_rate")) {
            info.put(key, jdbc.queryForObject("SELECT setting_value FROM hotel_settings WHERE setting_key = ?", String.class, key));
        }
        return info;
    }

    @Transactional
    public void saveHotelInfo(String name, String address, String phone, String email, String taxRate) {
        if (name.isBlank()) {
            throw new BookingException("Hotel name is required");
        }
        if (!email.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")) {
            throw new BookingException("Enter a valid email address");
        }
        BigDecimal tax = new BigDecimal(taxRate);
        if (tax.signum() < 0 || tax.compareTo(BigDecimal.valueOf(100)) > 0) {
            throw new BookingException("Tax rate must be between 0 and 100");
        }
        save("hotel.name", name.trim());
        save("hotel.address", address.trim());
        save("hotel.phone", phone.trim());
        save("hotel.email", email.trim());
        save("billing.tax_rate", tax.toPlainString());
    }

    private void save(String key, String value) {
        jdbc.update("UPDATE hotel_settings SET setting_value = ? WHERE setting_key = ?", value, key);
    }

    // ---- room types --------------------------------------------------------------------------

    public List<Map<String, Object>> roomTypes() {
        return jdbc.queryForList("SELECT id, code, name, default_price, default_capacity, description FROM room_types ORDER BY default_price");
    }

    @Transactional
    public void saveRoomType(Long id, String code, String name, BigDecimal price, int capacity, String description) {
        if (name.isBlank()) {
            throw new BookingException("Room type name is required");
        }
        if (price == null || price.signum() < 0) {
            throw new BookingException("Price must be zero or more");
        }
        if (id == null) {
            jdbc.update("INSERT INTO room_types (code, name, default_price, default_capacity, description) VALUES (?, ?, ?, ?, ?)",
                    code.toUpperCase().replace(' ', '_'), name.trim(), price, capacity, blankToNull(description));
        } else {
            jdbc.update("UPDATE room_types SET name = ?, default_price = ?, default_capacity = ?, description = ? WHERE id = ?",
                    name.trim(), price, capacity, blankToNull(description), id);
        }
    }

    // ---- administrator account ------------------------------------------------------------------

    @Transactional
    public void changePassword(long adminId, String current, String next, String confirm) {
        String hash = jdbc.queryForObject("SELECT password_hash FROM users WHERE id = ?", String.class, adminId);
        if (!encoder.matches(current, hash)) {
            throw new BookingException("The current password is wrong");
        }
        if (!next.equals(confirm)) {
            throw new BookingException("The new passwords do not match");
        }
        if (next.length() < 8 || !next.matches(".*[A-Za-z].*") || !next.matches(".*\\d.*")) {
            throw new BookingException("The new password must be at least 8 characters with a letter and a digit");
        }
        jdbc.update("UPDATE users SET password_hash = ? WHERE id = ?", encoder.encode(next), adminId);
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
```

## hotel-web/src/main/java/com/hotelweb/service/CustomerService.java

```java
package com.hotelweb.service;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.PreparedStatementCreator;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * Everything a registered customer can do. Booking uses the same rules as the desktop app:
 * the room row is locked, the nights are checked, and the reservation is written in one transaction.
 */
@Service
public class CustomerService {

    public static class BookingException extends RuntimeException {
        public BookingException(String message) {
            super(message);
        }
    }

    private final JdbcTemplate jdbc;
    private final PasswordEncoder encoder;

    public CustomerService(JdbcTemplate jdbc, PasswordEncoder encoder) {
        this.jdbc = jdbc;
        this.encoder = encoder;
    }

    // ---- account ------------------------------------------------------------------

    @Transactional
    public void register(String username, String password, String fullName, String email, String phone) {
        if (!username.matches("[A-Za-z0-9._-]{3,50}")) {
            throw new BookingException("Username must be 3 to 50 letters, digits, dot, dash or underscore");
        }
        if (password.length() < 8 || !password.matches(".*[A-Za-z].*") || !password.matches(".*\\d.*")) {
            throw new BookingException("Password must be at least 8 characters with a letter and a digit");
        }
        if (fullName.isBlank() || phone.isBlank()) {
            throw new BookingException("Full name and phone number are required");
        }
        if (!email.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")) {
            throw new BookingException("Enter a valid email address");
        }
        Long exists = jdbc.queryForObject("SELECT COUNT(*) FROM users WHERE username = ?", Long.class, username);
        if (exists != null && exists > 0) {
            throw new BookingException("That username is already taken");
        }
        Long roleId = jdbc.queryForObject("SELECT id FROM roles WHERE code = 'CUSTOMER'", Long.class);
        KeyHolder keys = new GeneratedKeyHolder();
        jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement(
                "INSERT INTO users (username, password_hash, full_name, email, role_id, active) VALUES (?, ?, ?, ?, ?, 1)",
                Statement.RETURN_GENERATED_KEYS);
            ps.setString(1, username);
            ps.setString(2, encoder.encode(password));
            ps.setString(3, fullName.trim());
            ps.setString(4, email.trim());
            ps.setLong(5, roleId);
            return ps;
        }, keys);
        long userId = keys.getKey().longValue();
        jdbc.update("INSERT INTO guests (full_name, phone, email, user_id) VALUES (?, ?, ?, ?)",
                fullName.trim(), phone.trim(), email.trim(), userId);
    }

    public long userIdFor(String username) {
        return jdbc.queryForObject("SELECT id FROM users WHERE username = ?", Long.class, username);
    }

    public Long guestIdFor(long userId) {
        List<Long> ids = jdbc.queryForList("SELECT id FROM guests WHERE user_id = ?", Long.class, userId);
        if (ids.isEmpty()) {
            throw new BookingException("No guest profile is linked to this account. Please contact the hotel.");
        }
        return ids.get(0);
    }

    public Map<String, Object> profile(long userId) {
        return jdbc.queryForMap("SELECT username, full_name, email FROM users WHERE id = ?", userId);
    }

    // ---- rooms ----------------------------------------------------------------------

    public List<Map<String, Object>> allRooms() {
        return jdbc.queryForList("""
                SELECT r.id, r.room_number, r.floor, rt.code AS category_code, rt.name AS category, r.capacity,
                       r.bed_configuration, r.price_per_night, r.status
                  FROM rooms r JOIN room_types rt ON rt.id = r.room_type_id
                 WHERE r.active = 1 ORDER BY r.room_number
                """);
    }

    public List<Map<String, Object>> categories() {
        return jdbc.queryForList("SELECT code, name FROM room_types ORDER BY default_price");
    }

    /** Rooms free for every night of the stay. Maintenance rooms are never shown. */
    public List<Map<String, Object>> search(LocalDate checkIn, LocalDate checkOut, int guests, String categoryCode) {
        validateDates(checkIn, checkOut);
        return jdbc.queryForList("""
                SELECT r.id, r.room_number, r.floor, rt.name AS category, r.capacity, r.bed_configuration, r.price_per_night
                  FROM rooms r JOIN room_types rt ON rt.id = r.room_type_id
                 WHERE r.active = 1 AND r.status <> 'MAINTENANCE' AND r.capacity >= ?
                   AND (? IS NULL OR rt.code = ?)
                   AND NOT EXISTS (SELECT 1 FROM room_nights n
                                    WHERE n.room_id = r.id AND n.stay_date >= ? AND n.stay_date < ?)
                 ORDER BY r.price_per_night, r.room_number
                """, guests, categoryCode, categoryCode, Date.valueOf(checkIn), Date.valueOf(checkOut));
    }

    /** Availability for one room: true when no night in the range is held. */
    public boolean isFree(long roomId, LocalDate checkIn, LocalDate checkOut) {
        Long held = jdbc.queryForObject(
            "SELECT COUNT(*) FROM room_nights WHERE room_id = ? AND stay_date >= ? AND stay_date < ?",
            Long.class, roomId, Date.valueOf(checkIn), Date.valueOf(checkOut));
        return held == null || held == 0;
    }

    // ---- booking ----------------------------------------------------------------------

    @Transactional
    public long book(long userId, long roomId, LocalDate checkIn, LocalDate checkOut, int guests) {
        validateDates(checkIn, checkOut);
        if (checkIn.isBefore(LocalDate.now())) {
            throw new BookingException("Check-in date cannot be in the past");
        }
        if (guests < 1) {
            throw new BookingException("Choose at least one guest");
        }
        long guestId = guestIdFor(userId);

        // Lock the room first, so two customers cannot book the same nights at the same time.
        Long lockedId = jdbc.queryForObject("SELECT id FROM rooms WHERE id = ? AND active = 1 FOR UPDATE", Long.class, roomId);
        if (lockedId == null) {
            throw new BookingException("This room is not available");
        }
        Map<String, Object> room = jdbc.queryForMap(
            "SELECT room_number, capacity, price_per_night, status FROM rooms WHERE id = ?", roomId);
        if ("MAINTENANCE".equals(room.get("status"))) {
            throw new BookingException("This room is under maintenance");
        }
        if (((Number) room.get("capacity")).intValue() < guests) {
            throw new BookingException("This room holds fewer guests than you selected");
        }
        Long held = jdbc.queryForObject(
            "SELECT COUNT(*) FROM room_nights WHERE room_id = ? AND stay_date >= ? AND stay_date < ? FOR SHARE",
            Long.class, roomId, Date.valueOf(checkIn), Date.valueOf(checkOut));
        if (held != null && held > 0) {
            throw new BookingException("This room is already booked for those dates. Please choose other dates.");
        }

        KeyHolder keys = new GeneratedKeyHolder();
        jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement("""
                INSERT INTO reservations (confirmation_number, guest_id, check_in_date, check_out_date, status,
                                          adults, children, discount_type, discount_value, discount_amount, created_by)
                VALUES (?, ?, ?, ?, 'PENDING', ?, 0, 'NONE', 0, 0, ?)
                """, Statement.RETURN_GENERATED_KEYS);
            ps.setString(1, "TMP-" + System.nanoTime());
            ps.setLong(2, guestId);
            ps.setDate(3, Date.valueOf(checkIn));
            ps.setDate(4, Date.valueOf(checkOut));
            ps.setInt(5, guests);
            ps.setLong(6, userId);
            return ps;
        }, keys);
        long reservationId = keys.getKey().longValue();

        jdbc.update("UPDATE reservations SET confirmation_number = CONCAT('HMS-', DATE_FORMAT(CURDATE(), '%Y%m%d'), '-', LPAD(id, 4, '0')) WHERE id = ?", reservationId);
        jdbc.update("INSERT INTO reservation_rooms (reservation_id, room_id, nightly_rate) VALUES (?, ?, ?)",
                reservationId, roomId, room.get("price_per_night"));
        for (LocalDate d = checkIn; d.isBefore(checkOut); d = d.plusDays(1)) {
            jdbc.update("INSERT INTO room_nights (room_id, stay_date, reservation_id) VALUES (?, ?, ?)",
                    roomId, Date.valueOf(d), reservationId);
        }
        return reservationId;
    }

    public List<Map<String, Object>> myBookings(long userId) {
        return jdbc.queryForList("""
                SELECT r.id, r.confirmation_number, r.check_in_date, r.check_out_date, r.status, r.adults,
                       (SELECT GROUP_CONCAT(rm.room_number ORDER BY rm.room_number SEPARATOR ', ')
                          FROM reservation_rooms rr JOIN rooms rm ON rm.id = rr.room_id WHERE rr.reservation_id = r.id) AS rooms,
                       (SELECT COALESCE(SUM(rr.nightly_rate), 0) * DATEDIFF(r.check_out_date, r.check_in_date)
                          FROM reservation_rooms rr WHERE rr.reservation_id = r.id) AS room_charge,
                       (SELECT i.balance_due FROM invoices i WHERE i.reservation_id = r.id AND i.status <> 'VOID'
                         ORDER BY i.id DESC LIMIT 1) AS balance_due
                  FROM reservations r
                  JOIN guests g ON g.id = r.guest_id
                 WHERE g.user_id = ?
                 ORDER BY r.check_in_date DESC, r.id DESC
                """, userId);
    }

    public Map<String, Object> myBooking(long userId, long reservationId) {
        List<Map<String, Object>> rows = myBookings(userId);
        return rows.stream().filter(r -> ((Number) r.get("id")).longValue() == reservationId).findFirst()
                .orElseThrow(() -> new BookingException("Booking not found"));
    }

    @Transactional
    public void cancel(long userId, long reservationId, String reason) {
        Map<String, Object> b = myBooking(userId, reservationId);
        String status = (String) b.get("status");
        LocalDate checkIn = ((Date) b.get("check_in_date")).toLocalDate();
        if (!(status.equals("PENDING") || status.equals("CONFIRMED"))) {
            throw new BookingException("Only a pending or confirmed booking can be cancelled");
        }
        if (!checkIn.isAfter(LocalDate.now())) {
            throw new BookingException("A stay that has started cannot be cancelled online. Please contact the hotel.");
        }
        BigDecimal paid = jdbc.queryForObject(
            "SELECT COALESCE(SUM(p.amount), 0) FROM payments p JOIN invoices i ON i.id = p.invoice_id "
                + "WHERE i.reservation_id = ? AND p.status = 'COMPLETED'", BigDecimal.class, reservationId);
        if (paid != null && paid.signum() > 0) {
            throw new BookingException("This booking has payments. Please contact the hotel for a refund before cancelling.");
        }
        jdbc.update("UPDATE reservations SET status = 'CANCELLED', cancellation_reason = ? WHERE id = ?",
                reason == null || reason.isBlank() ? "Cancelled by guest" : reason.trim(), reservationId);
        jdbc.update("DELETE FROM room_nights WHERE reservation_id = ?", reservationId);
    }

    // ---- payment --------------------------------------------------------------------------

    /**
     * Pays the bill of a booking. The payment is recorded as made by card. No real card
     * network is contacted; this is a demonstration of the payment record.
     */
    @Transactional
    public Map<String, Object> pay(long userId, long reservationId, BigDecimal amount, String cardLast4) {
        Map<String, Object> b = myBooking(userId, reservationId);
        if (amount == null || amount.signum() <= 0) {
            throw new BookingException("Enter the amount to pay");
        }
        if (cardLast4 == null || !cardLast4.matches("\\d{4}")) {
            throw new BookingException("Enter the last four digits of the card");
        }
        if ("CANCELLED".equals(b.get("status"))) {
            throw new BookingException("This booking was cancelled");
        }

        Long invoiceId = invoiceFor(reservationId, b);
        Map<String, Object> inv = jdbc.queryForMap(
            "SELECT id, balance_due FROM invoices WHERE id = ?", invoiceId);
        BigDecimal balance = (BigDecimal) inv.get("balance_due");
        if (balance.signum() <= 0) {
            throw new BookingException("This booking is already paid");
        }
        if (amount.compareTo(balance) > 0) {
            throw new BookingException("The amount is more than the balance due (" + balance.toPlainString() + ")");
        }

        jdbc.update("""
                INSERT INTO payments (invoice_id, amount, method, reference, status, paid_at)
                VALUES (?, ?, 'CARD', ?, 'COMPLETED', NOW())
                """, invoiceId, amount, "CARD-XXXX" + cardLast4);
        BigDecimal newPaid = (BigDecimal) jdbc.queryForObject(
            "SELECT COALESCE(SUM(amount), 0) FROM payments WHERE invoice_id = ? AND status = 'COMPLETED'",
            BigDecimal.class, invoiceId);
        BigDecimal total = (BigDecimal) jdbc.queryForObject("SELECT total_amount FROM invoices WHERE id = ?", BigDecimal.class, invoiceId);
        BigDecimal newBalance = total.subtract(newPaid).max(BigDecimal.ZERO);
        String status = newBalance.signum() == 0 ? "PAID" : "PARTIALLY_PAID";
        jdbc.update("UPDATE invoices SET paid_amount = ?, balance_due = ?, status = ? WHERE id = ?",
                newPaid, newBalance, status, invoiceId);
        return Map.of("invoiceId", invoiceId, "balance", newBalance, "status", status);
    }

    /** The bill for a booking. Created on the first payment, from the locked nightly rates. */
    private Long invoiceFor(long reservationId, Map<String, Object> booking) {
        List<Long> existing = jdbc.queryForList(
            "SELECT id FROM invoices WHERE reservation_id = ? AND status <> 'VOID' ORDER BY id DESC LIMIT 1", Long.class, reservationId);
        if (!existing.isEmpty()) {
            return existing.get(0);
        }
        BigDecimal roomCharge = (BigDecimal) booking.get("room_charge");
        BigDecimal taxRate = new BigDecimal(jdbc.queryForObject(
            "SELECT setting_value FROM hotel_settings WHERE setting_key = 'billing.tax_rate'", String.class));
        BigDecimal tax = roomCharge.multiply(taxRate).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
        BigDecimal total = roomCharge.add(tax);

        KeyHolder keys = new GeneratedKeyHolder();
        jdbc.update(con -> {
            PreparedStatement ps = con.prepareStatement("""
                INSERT INTO invoices (invoice_number, reservation_id, guest_id, status, subtotal, tax_rate, tax_amount,
                                      discount_amount, total_amount, paid_amount, balance_due)
                SELECT 'TMP', r.id, r.guest_id, 'OPEN', ?, ?, ?, 0, ?, 0, ? FROM reservations r WHERE r.id = ?
                """, Statement.RETURN_GENERATED_KEYS);
            ps.setBigDecimal(1, roomCharge);
            ps.setBigDecimal(2, taxRate);
            ps.setBigDecimal(3, tax);
            ps.setBigDecimal(4, total);
            ps.setBigDecimal(5, total);
            ps.setLong(6, reservationId);
            return ps;
        }, keys);
        long invoiceId = keys.getKey().longValue();
        jdbc.update("UPDATE invoices SET invoice_number = CONCAT('INV-', DATE_FORMAT(CURDATE(), '%Y%m%d'), '-', LPAD(id, 6, '0')) WHERE id = ?", invoiceId);
        jdbc.update("""
                INSERT INTO invoice_items (invoice_id, item_type, description, room_id, quantity, unit_price, line_total)
                SELECT ?, 'ROOM', CONCAT('Room ', rm.room_number, ', ', DATEDIFF(r.check_out_date, r.check_in_date), ' night(s)'),
                       rm.id, DATEDIFF(r.check_out_date, r.check_in_date), rr.nightly_rate,
                       rr.nightly_rate * DATEDIFF(r.check_out_date, r.check_in_date)
                  FROM reservation_rooms rr JOIN rooms rm ON rm.id = rr.room_id JOIN reservations r ON r.id = rr.reservation_id
                 WHERE rr.reservation_id = ?
                """, invoiceId, reservationId);
        return invoiceId;
    }

    public List<Map<String, Object>> myPayments(long userId) {
        return jdbc.queryForList("""
                SELECT p.paid_at, p.amount, p.method, p.reference, p.status, i.invoice_number, r.confirmation_number
                  FROM payments p
                  JOIN invoices i ON i.id = p.invoice_id
                  JOIN reservations r ON r.id = i.reservation_id
                  JOIN guests g ON g.id = r.guest_id
                 WHERE g.user_id = ?
                 ORDER BY p.paid_at DESC, p.id DESC
                """, userId);
    }

    public Map<String, Object> bill(long userId, long reservationId) {
        myBooking(userId, reservationId);
        List<Map<String, Object>> rows = jdbc.queryForList(
            "SELECT invoice_number, total_amount, paid_amount, balance_due, status FROM invoices WHERE reservation_id = ? AND status <> 'VOID' ORDER BY id DESC LIMIT 1",
            reservationId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    // ---- helpers ------------------------------------------------------------------------

    private static void validateDates(LocalDate checkIn, LocalDate checkOut) {
        if (checkIn == null || checkOut == null) {
            throw new BookingException("Choose the check-in and check-out dates");
        }
        if (!checkOut.isAfter(checkIn)) {
            throw new BookingException("Check-out must be after check-in");
        }
    }
}
```

## hotel-web/src/main/java/com/hotelweb/web/AdminController.java

```java
package com.hotelweb.web;

import com.hotelweb.service.AdminService;
import com.hotelweb.service.CustomerService.BookingException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;

/** Administrator panel: dashboard, rooms, reservations, users, payments, hotel information, room types, account. */
@Controller
public class AdminController {

    private final AdminService admin;

    public AdminController(AdminService admin) {
        this.admin = admin;
    }

    @GetMapping("/admin")
    public String dashboard(Model model) {
        model.addAttribute("d", admin.dashboard());
        model.addAttribute("recent", admin.reservations(null).stream().limit(8).toList());
        return "admin/dashboard";
    }

    // ---- rooms --------------------------------------------------------------------------

    @GetMapping("/admin/rooms")
    public String rooms(Model model) {
        model.addAttribute("rooms", admin.rooms());
        return "admin/rooms";
    }

    @GetMapping("/admin/rooms/new")
    public String newRoom(Model model) {
        model.addAttribute("types", admin.roomTypes());
        return "admin/room-form";
    }

    @PostMapping("/admin/rooms/new")
    public String addRoom(@RequestParam String roomNumber, @RequestParam String typeCode, @RequestParam int floor,
                          @RequestParam int capacity, @RequestParam BigDecimal price,
                          @RequestParam(required = false) String bed, @RequestParam(required = false) String description,
                          RedirectAttributes flash) {
        try {
            admin.addRoom(roomNumber.trim(), typeCode, floor, capacity, price, bed, description);
            flash.addFlashAttribute("ok", "Room " + roomNumber + " added.");
            return "redirect:/admin/rooms";
        } catch (BookingException e) {
            flash.addFlashAttribute("error", e.getMessage());
            return "redirect:/admin/rooms/new";
        }
    }

    @GetMapping("/admin/rooms/{id}/edit")
    public String editRoom(@PathVariable long id, Model model) {
        model.addAttribute("room", admin.room(id));
        return "admin/room-edit";
    }

    @PostMapping("/admin/rooms/{id}/edit")
    public String updateRoom(@PathVariable long id, @RequestParam int capacity, @RequestParam BigDecimal price,
                             @RequestParam(required = false) String bed, @RequestParam(required = false) String description,
                             RedirectAttributes flash) {
        try {
            admin.updateRoom(id, capacity, price, bed, description);
            flash.addFlashAttribute("ok", "Room updated.");
        } catch (BookingException e) {
            flash.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/admin/rooms/" + id + "/edit";
    }

    @PostMapping("/admin/rooms/{id}/availability")
    public String availability(@PathVariable long id, @RequestParam String status, RedirectAttributes flash) {
        try {
            admin.setRoomAvailability(id, status);
            flash.addFlashAttribute("ok", "Room availability changed to " + status.toLowerCase() + ".");
        } catch (BookingException e) {
            flash.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/admin/rooms";
    }

    @PostMapping("/admin/rooms/{id}/delete")
    public String deleteRoom(@PathVariable long id, RedirectAttributes flash) {
        try {
            admin.deleteRoom(id);
            flash.addFlashAttribute("ok", "Room removed from the list.");
        } catch (BookingException e) {
            flash.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/admin/rooms";
    }

    // ---- reservations ---------------------------------------------------------------------

    @GetMapping("/admin/reservations")
    public String reservations(@RequestParam(required = false) String status, Model model) {
        model.addAttribute("reservations", admin.reservations(status == null || status.isBlank() ? null : status));
        model.addAttribute("status", status);
        return "admin/reservations";
    }

    @GetMapping("/admin/reservations/{id}")
    public String reservation(@PathVariable long id, Model model) {
        model.addAttribute("r", admin.reservation(id));
        model.addAttribute("rooms", admin.reservationRooms(id));
        return "admin/reservation";
    }

    /** Covers confirm booking, cancel booking and update booking status. */
    @PostMapping("/admin/reservations/{id}/status")
    public String reservationStatus(@PathVariable long id, @RequestParam String next,
                                    @RequestParam(required = false) String reason, RedirectAttributes flash) {
        try {
            admin.setReservationStatus(id, next, reason);
            flash.addFlashAttribute("ok", "Booking is now " + next.toLowerCase().replace('_', ' ') + ".");
        } catch (BookingException e) {
            flash.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/admin/reservations/" + id;
    }

    // ---- users ------------------------------------------------------------------------------

    @GetMapping("/admin/users")
    public String users(@RequestParam(required = false) String q, Model model) {
        model.addAttribute("users", admin.users(q));
        model.addAttribute("q", q);
        return "admin/users";
    }

    @GetMapping("/admin/users/{id}")
    public String user(@PathVariable long id, Model model) {
        model.addAttribute("u", admin.user(id));
        return "admin/user";
    }

    @PostMapping("/admin/users/{id}/active")
    public String setActive(@PathVariable long id, @RequestParam boolean active,
                            @AuthenticationPrincipal UserDetails me, RedirectAttributes flash) {
        try {
            admin.setUserActive(admin.userIdFor(me.getUsername()), id, active);
            flash.addFlashAttribute("ok", active ? "User unblocked." : "User blocked.");
        } catch (BookingException e) {
            flash.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/admin/users/" + id;
    }

    // ---- payments -----------------------------------------------------------------------------

    @GetMapping("/admin/payments")
    public String payments(Model model) {
        model.addAttribute("payments", admin.payments());
        model.addAttribute("revenue", admin.totalRevenue());
        return "admin/payments";
    }

    // ---- hotel information and room types -------------------------------------------------------

    @GetMapping("/admin/hotel")
    public String hotel(Model model) {
        model.addAttribute("info", admin.hotelInfo());
        return "admin/hotel";
    }

    @PostMapping("/admin/hotel")
    public String saveHotel(@RequestParam String name, @RequestParam String address, @RequestParam String phone,
                            @RequestParam String email, @RequestParam String taxRate, RedirectAttributes flash) {
        try {
            admin.saveHotelInfo(name, address, phone, email, taxRate);
            flash.addFlashAttribute("ok", "Hotel information saved.");
        } catch (BookingException | NumberFormatException e) {
            flash.addFlashAttribute("error", e instanceof BookingException ? e.getMessage() : "Tax rate must be a number");
        }
        return "redirect:/admin/hotel";
    }

    @GetMapping("/admin/room-types")
    public String roomTypes(Model model) {
        model.addAttribute("types", admin.roomTypes());
        return "admin/room-types";
    }

    @PostMapping("/admin/room-types")
    public String saveRoomType(@RequestParam(required = false) Long id, @RequestParam(required = false) String code,
                               @RequestParam String name, @RequestParam BigDecimal price, @RequestParam int capacity,
                               @RequestParam(required = false) String description, RedirectAttributes flash) {
        try {
            admin.saveRoomType(id, code == null ? name : code, name, price, capacity, description);
            flash.addFlashAttribute("ok", "Room type saved. New prices apply to new bookings.");
        } catch (BookingException e) {
            flash.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/admin/room-types";
    }

    // ---- administrator account ----------------------------------------------------------------

    @GetMapping("/admin/account")
    public String account() {
        return "admin/account";
    }

    @PostMapping("/admin/account/password")
    public String changePassword(@AuthenticationPrincipal UserDetails me, @RequestParam String current,
                                 @RequestParam String next, @RequestParam String confirm, RedirectAttributes flash) {
        try {
            admin.changePassword(admin.userIdFor(me.getUsername()), current, next, confirm);
            flash.addFlashAttribute("ok", "Password changed.");
        } catch (BookingException e) {
            flash.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/admin/account";
    }
}
```

## hotel-web/src/main/java/com/hotelweb/web/CustomerController.java

```java
package com.hotelweb.web;

import com.hotelweb.service.CustomerService;
import com.hotelweb.service.CustomerService.BookingException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Customer pages: rooms, search, booking, my bookings, cancellation, payment. */
@Controller
public class CustomerController {

    private final CustomerService customers;

    public CustomerController(CustomerService customers) {
        this.customers = customers;
    }

    private long me(UserDetails user) {
        return customers.userIdFor(user.getUsername());
    }

    @GetMapping("/user")
    public String dashboard(@AuthenticationPrincipal UserDetails user, Model model) {
        long id = me(user);
        model.addAttribute("profile", customers.profile(id));
        model.addAttribute("bookings", customers.myBookings(id));
        return "user/dashboard";
    }

    @GetMapping("/user/rooms")
    public String rooms(@AuthenticationPrincipal UserDetails user, Model model) {
        model.addAttribute("rooms", customers.allRooms());
        return "user/rooms";
    }

    @GetMapping("/user/search")
    public String search(@RequestParam(required = false) String checkIn,
                         @RequestParam(required = false) String checkOut,
                         @RequestParam(defaultValue = "1") int guests,
                         @RequestParam(required = false) String category,
                         Model model) {
        model.addAttribute("categories", customers.categories());
        model.addAttribute("guests", guests);
        model.addAttribute("category", category);
        if (checkIn != null && checkOut != null && !checkIn.isBlank() && !checkOut.isBlank()) {
            LocalDate in = LocalDate.parse(checkIn);
            LocalDate out = LocalDate.parse(checkOut);
            model.addAttribute("checkIn", in);
            model.addAttribute("checkOut", out);
            try {
                model.addAttribute("results", customers.search(in, out, guests, blank(category)));
            } catch (BookingException e) {
                model.addAttribute("error", e.getMessage());
            }
        }
        return "user/search";
    }

    @PostMapping("/user/book")
    public String book(@AuthenticationPrincipal UserDetails user, @RequestParam long roomId,
                       @RequestParam String checkIn, @RequestParam String checkOut,
                       @RequestParam int guests, RedirectAttributes flash) {
        try {
            long reservationId = customers.book(me(user), roomId, LocalDate.parse(checkIn), LocalDate.parse(checkOut), guests);
            flash.addFlashAttribute("ok", "Booking request sent. The hotel will confirm it shortly.");
            return "redirect:/user/bookings/" + reservationId;
        } catch (BookingException e) {
            flash.addFlashAttribute("error", e.getMessage());
            return "redirect:/user/search?checkIn=" + checkIn + "&checkOut=" + checkOut + "&guests=" + guests;
        }
    }

    @GetMapping("/user/bookings")
    public String bookings(@AuthenticationPrincipal UserDetails user, Model model) {
        model.addAttribute("bookings", customers.myBookings(me(user)));
        return "user/bookings";
    }

    @GetMapping("/user/bookings/{id}")
    public String booking(@AuthenticationPrincipal UserDetails user, @PathVariable long id, Model model) {
        try {
            long userId = me(user);
            model.addAttribute("b", customers.myBooking(userId, id));
            model.addAttribute("bill", customers.bill(userId, id));
            return "user/booking";
        } catch (BookingException e) {
            return "redirect:/user/bookings";
        }
    }

    @PostMapping("/user/bookings/{id}/cancel")
    public String cancel(@AuthenticationPrincipal UserDetails user, @PathVariable long id,
                         @RequestParam(required = false) String reason, RedirectAttributes flash) {
        try {
            customers.cancel(me(user), id, reason);
            flash.addFlashAttribute("ok", "Your booking was cancelled.");
        } catch (BookingException e) {
            flash.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/user/bookings/" + id;
    }

    @PostMapping("/user/bookings/{id}/pay")
    public String pay(@AuthenticationPrincipal UserDetails user, @PathVariable long id,
                      @RequestParam BigDecimal amount, @RequestParam String cardLast4, RedirectAttributes flash) {
        try {
            customers.pay(me(user), id, amount, cardLast4.trim());
            flash.addFlashAttribute("ok", "Payment of " + amount.toPlainString() + " recorded.");
        } catch (BookingException e) {
            flash.addFlashAttribute("error", e.getMessage());
        } catch (RuntimeException e) {
            flash.addFlashAttribute("error", "Payment could not be recorded. Check the amount and card digits.");
        }
        return "redirect:/user/bookings/" + id;
    }

    @GetMapping("/user/payments")
    public String payments(@AuthenticationPrincipal UserDetails user, Model model) {
        model.addAttribute("payments", customers.myPayments(me(user)));
        return "user/payments";
    }

    private static String blank(String s) {
        return s == null || s.isBlank() ? null : s;
    }
}
```

## hotel-web/src/main/java/com/hotelweb/web/PublicController.java

```java
package com.hotelweb.web;

import com.hotelweb.service.CustomerService;
import com.hotelweb.service.CustomerService.BookingException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/** Home page, the two sign-in pages, and customer registration. */
@Controller
public class PublicController {

    private final CustomerService customers;

    public PublicController(CustomerService customers) {
        this.customers = customers;
    }

    @GetMapping("/")
    public String home() {
        return "index";
    }

    @GetMapping("/admin-login")
    public String adminLogin() {
        return "admin-login";
    }

    @GetMapping("/user-login")
    public String userLogin() {
        return "user-login";
    }

    @GetMapping("/user-register")
    public String registerForm() {
        return "user-register";
    }

    @PostMapping("/user-register")
    public String register(@RequestParam String username, @RequestParam String password,
                           @RequestParam String confirm, @RequestParam String fullName,
                           @RequestParam String email, @RequestParam String phone, Model model) {
        try {
            if (!password.equals(confirm)) {
                throw new BookingException("The passwords do not match");
            }
            customers.register(username.trim(), password, fullName, email, phone);
            return "redirect:/user-login?registered";
        } catch (BookingException e) {
            model.addAttribute("error", e.getMessage());
            model.addAttribute("username", username);
            model.addAttribute("fullName", fullName);
            model.addAttribute("email", email);
            model.addAttribute("phone", phone);
            return "user-register";
        }
    }
}
```

## hotel-web/src/main/resources/application.properties

```properties
# Hotel Management web (Spring Boot).
# Database settings come from config/application-local.properties on this computer,
# or from environment variables when hosted (see README in this folder).
spring.application.name=hotel-web
server.port=${PORT:8080}

spring.datasource.url=jdbc:mysql://${DB_HOST:127.0.0.1}:${DB_PORT:3306}/${DB_NAME:hotel_management}?sslMode=REQUIRED&serverTimezone=UTC
spring.datasource.username=${DB_USER:hms_app}
spring.datasource.password=${DB_PASSWORD:}

spring.thymeleaf.cache=false
spring.mvc.format.date=yyyy-MM-dd
```

## hotel-web/src/main/resources/static/style.css

```css
:root { --brand: #1F4E79; --accent: #2E86AB; --ink: #1C2733; --muted: #5B6B7A; --bg: #F4F6F9; --card: #FFFFFF; --line: #D9DEE5; --bad: #C62828; --good: #2E7D32; }
* { box-sizing: border-box; }
body { margin: 0; background: var(--bg); color: var(--ink); font: 15px/1.5 "Segoe UI", Arial, sans-serif; }
a { color: var(--brand); }
.top { background: #13283D; color: #fff; padding: 12px 24px; display: flex; flex-wrap: wrap; justify-content: space-between; align-items: center; gap: 10px; }
.top h1 { font-size: 17px; margin: 0; }
.top .brand { color: #fff; text-decoration: none; }
.top nav { display: flex; flex-wrap: wrap; align-items: center; gap: 4px; }
.top nav a { color: #D7E3EE; text-decoration: none; padding: 6px 10px; border-radius: 6px; font-size: 14px; }
.top nav a:hover { background: rgba(255,255,255,.1); color: #fff; }
.top.admin { background: #3A1F4F; }
.top button { background: transparent; color: #fff; border: 1px solid rgba(255,255,255,.5); border-radius: 6px; padding: 6px 12px; cursor: pointer; margin-left: 6px; }
form.inline { display: inline; }
main { max-width: 1100px; margin: 0 auto; padding: 24px; }
h2 { color: var(--brand); font-size: 20px; margin: 26px 0 12px; }
h2:first-child { margin-top: 0; }
.card { background: var(--card); border: 1px solid var(--line); border-radius: 12px; padding: 20px; }
.grid { display: grid; grid-template-columns: repeat(auto-fit, minmax(180px, 1fr)); gap: 14px; }
.stat b { display: block; font-size: 26px; color: var(--brand); }
.stat span { color: var(--muted); font-size: 13px; }
table { width: 100%; border-collapse: collapse; background: var(--card); border: 1px solid var(--line); margin-bottom: 8px; }
th, td { text-align: left; padding: 9px 12px; border-bottom: 1px solid var(--line); font-size: 14px; vertical-align: top; }
th { color: var(--muted); font-weight: 600; background: #FAFBFC; }
.table-wrap { overflow-x: auto; }
.badge { display: inline-block; padding: 2px 9px; border-radius: 999px; font-size: 12px; background: #E9EEF4; }
.ok { background: #E8F5E9; color: var(--good); border-radius: 8px; padding: 10px 14px; font-weight: 600; }
.error { background: #FDECEA; color: var(--bad); border-radius: 8px; padding: 10px 14px; font-weight: 600; }
.actions { display: flex; flex-wrap: wrap; gap: 8px; align-items: center; margin: 10px 0 16px; }
.btn { display: inline-block; background: var(--brand); color: #fff; border: 0; border-radius: 8px; padding: 9px 14px; font-size: 14px; font-weight: 600; cursor: pointer; text-decoration: none; }
.btn-alt { background: #E9EEF4; color: var(--brand); }
.btn-danger { background: var(--bad); }
.form { display: grid; grid-template-columns: repeat(auto-fit, minmax(220px, 1fr)); gap: 12px 16px; align-items: end; }
.form label { display: block; font-size: 13px; color: var(--muted); margin-bottom: 4px; }
input, select, textarea { width: 100%; padding: 9px 11px; border: 1px solid var(--line); border-radius: 8px; font: inherit; background: #fff; }
.note { color: var(--muted); font-size: 14px; }
.hero { background: linear-gradient(135deg, #13283D, #2E86AB); color: #fff; border-radius: 14px; padding: 40px 28px; }
.hero h2 { color: #fff; margin: 0 0 8px; font-size: 26px; }
.hero p { margin: 0 0 18px; opacity: .92; }
.center { min-height: 100vh; display: flex; align-items: center; justify-content: center; background: linear-gradient(135deg, #13283D, #2E86AB); padding: 16px; }
.login { background: var(--card); border-radius: 14px; padding: 32px; width: 100%; max-width: 400px; box-shadow: 0 12px 40px rgba(0,0,0,.25); }
.login h1 { color: var(--brand); font-size: 22px; margin: 0 0 4px; }
.login p.sub { color: var(--muted); margin: 0 0 18px; }
.login label { display: block; font-size: 13px; color: var(--muted); margin: 10px 0 4px; }
.login input { margin-bottom: 4px; }
.login .btn { display: block; width: 100%; margin-top: 14px; text-align: center; }
.login .links { text-align: center; margin-top: 14px; font-size: 14px; }
```

## hotel-web/src/main/resources/templates/admin/account.html

```html
<!doctype html>
<html lang="en" xmlns:th="http://www.thymeleaf.org">
<head th:replace="~{fragments :: head('My account')}"></head>
<body>
<div th:replace="~{fragments :: adminNav}"></div>
<main>
  <div th:replace="~{fragments :: flash}"></div>
  <h2>Change my password</h2>
  <form class="card form" method="post" th:action="@{/admin/account/password}">
    <div><label for="current">Current password</label><input id="current" name="current" type="password" autocomplete="current-password" required></div>
    <div><label for="next">New password</label><input id="next" name="next" type="password" autocomplete="new-password" required></div>
    <div><label for="confirm">Confirm new password</label><input id="confirm" name="confirm" type="password" autocomplete="new-password" required></div>
    <div><button class="btn" type="submit">Change password</button></div>
  </form>
  <p class="note">The new password must be at least 8 characters, with a letter and a digit.</p>
</main>
</body>
</html>
```

## hotel-web/src/main/resources/templates/admin/dashboard.html

```html
<!doctype html>
<html lang="en" xmlns:th="http://www.thymeleaf.org">
<head th:replace="~{fragments :: head('Admin dashboard')}"></head>
<body>
<div th:replace="~{fragments :: adminNav}"></div>
<main>
  <div th:replace="~{fragments :: flash}"></div>
  <h2>Dashboard</h2>
  <div class="grid">
    <div class="card stat"><b th:text="${d.total_rooms}">0</b><span>total rooms</span></div>
    <div class="card stat"><b th:text="${d.available_rooms}">0</b><span>available rooms</span></div>
    <div class="card stat"><b th:text="${d.booked_rooms}">0</b><span>booked rooms</span></div>
    <div class="card stat"><b th:text="${d.total_reservations}">0</b><span>total reservations</span></div>
    <div class="card stat"><b th:text="${d.registered_customers}">0</b><span>registered customers</span></div>
    <div class="card stat"><b th:text="${#numbers.formatDecimal(d.total_revenue, 1, 'COMMA', 2, 'POINT')}">0.00</b><span>total revenue</span></div>
  </div>

  <h2>Latest reservations</h2>
  <div class="table-wrap">
    <table>
      <thead><tr><th>Confirmation</th><th>Guest</th><th>Rooms</th><th>Check-in</th><th>Status</th></tr></thead>
      <tbody>
        <tr th:each="r : ${recent}">
          <td><a th:href="@{/admin/reservations/{id}(id=${r.id})}" th:text="${r.confirmation_number}"></a></td>
          <td th:text="${r.guest}"></td>
          <td th:text="${r.rooms}"></td>
          <td th:text="${#dates.format(r.check_in_date, 'dd MMM yyyy')}"></td>
          <td><span class="badge" th:text="${r.status}"></span></td>
        </tr>
        <tr th:if="${#lists.isEmpty(recent)}"><td colspan="5">No reservations yet</td></tr>
      </tbody>
    </table>
  </div>
</main>
</body>
</html>
```

## hotel-web/src/main/resources/templates/admin/hotel.html

```html
<!doctype html>
<html lang="en" xmlns:th="http://www.thymeleaf.org">
<head th:replace="~{fragments :: head('Hotel information')}"></head>
<body>
<div th:replace="~{fragments :: adminNav}"></div>
<main>
  <div th:replace="~{fragments :: flash}"></div>
  <h2>Hotel information</h2>
  <form class="card form" method="post" th:action="@{/admin/hotel}">
    <div><label for="name">Hotel name</label><input id="name" name="name" th:value="${info['hotel.name']}" required></div>
    <div><label for="phone">Phone</label><input id="phone" name="phone" th:value="${info['hotel.phone']}" required></div>
    <div><label for="email">Email</label><input id="email" name="email" type="email" th:value="${info['hotel.email']}" required></div>
    <div><label for="taxRate">Tax rate (%)</label><input id="taxRate" name="taxRate" type="number" step="0.01" min="0" max="100" th:value="${info['billing.tax_rate']}" required></div>
    <div style="grid-column: 1 / -1"><label for="address">Address</label><input id="address" name="address" th:value="${info['hotel.address']}" required></div>
    <div><button class="btn" type="submit">Save hotel information</button></div>
  </form>
  <p class="note">Room prices are changed on the Rooms page, and room type prices on the Room types page.</p>
</main>
</body>
</html>
```

## hotel-web/src/main/resources/templates/admin/payments.html

```html
<!doctype html>
<html lang="en" xmlns:th="http://www.thymeleaf.org">
<head th:replace="~{fragments :: head('Payments')}"></head>
<body>
<div th:replace="~{fragments :: adminNav}"></div>
<main>
  <h2>Payments</h2>
  <div class="grid" style="margin-bottom:12px">
    <div class="card stat"><b th:text="${#numbers.formatDecimal(revenue, 1, 'COMMA', 2, 'POINT')}">0.00</b><span>total revenue</span></div>
  </div>
  <div class="table-wrap">
    <table>
      <thead><tr><th>Date</th><th>Invoice</th><th>Booking</th><th>Guest</th><th>Amount</th><th>Method</th><th>Reference</th><th>Status</th></tr></thead>
      <tbody>
        <tr th:each="p : ${payments}">
          <td th:text="${#temporals.format(p.paid_at, 'dd MMM yyyy HH:mm')}"></td>
          <td th:text="${p.invoice_number}"></td>
          <td th:text="${p.confirmation_number}"></td>
          <td th:text="${p.guest}"></td>
          <td th:text="${#numbers.formatDecimal(p.amount, 1, 'COMMA', 2, 'POINT')}"></td>
          <td th:text="${p.method}"></td>
          <td th:text="${p.reference}"></td>
          <td><span class="badge" th:text="${p.status}"></span></td>
        </tr>
        <tr th:if="${#lists.isEmpty(payments)}"><td colspan="8">No payments yet</td></tr>
      </tbody>
    </table>
  </div>
</main>
</body>
</html>
```

## hotel-web/src/main/resources/templates/admin/reservation.html

```html
<!doctype html>
<html lang="en" xmlns:th="http://www.thymeleaf.org">
<head th:replace="~{fragments :: head('Reservation')}"></head>
<body>
<div th:replace="~{fragments :: adminNav}"></div>
<main>
  <div th:replace="~{fragments :: flash}"></div>
  <h2 th:text="'Reservation ' + ${r.confirmation_number}">Reservation</h2>

  <div class="card">
    <p><b>Guest:</b> <span th:text="${r.guest}"></span> · <span th:text="${r.phone}"></span> · <span th:text="${r.email}"></span></p>
    <p><b>Dates:</b> <span th:text="${#dates.format(r.check_in_date, 'dd MMM yyyy')}"></span> to
       <span th:text="${#dates.format(r.check_out_date, 'dd MMM yyyy')}"></span> · <b>Guests:</b> <span th:text="${r.adults}"></span></p>
    <p><b>Status:</b> <span class="badge" th:text="${r.status}"></span></p>
    <p th:if="${r.cancellation_reason}"><b>Reason:</b> <span th:text="${r.cancellation_reason}"></span></p>
    <p><b>Rooms:</b>
      <span th:each="rm, st : ${rooms}"><span th:text="${rm.room_number}"></span><span th:if="${!st.last}">, </span></span>
    </p>
  </div>

  <h2>Actions</h2>
  <div class="actions">
    <form class="inline" method="post" th:action="@{/admin/reservations/{id}/status(id=${r.id})}" th:if="${r.status == 'PENDING'}">
      <input type="hidden" name="next" value="CONFIRMED">
      <button class="btn" type="submit">Confirm booking</button>
    </form>
    <form class="inline" method="post" th:action="@{/admin/reservations/{id}/status(id=${r.id})}" th:if="${r.status == 'CONFIRMED'}">
      <input type="hidden" name="next" value="CHECKED_IN">
      <button class="btn" type="submit">Mark checked in</button>
    </form>
    <form class="inline" method="post" th:action="@{/admin/reservations/{id}/status(id=${r.id})}" th:if="${r.status == 'CHECKED_IN'}">
      <input type="hidden" name="next" value="CHECKED_OUT">
      <button class="btn" type="submit">Mark checked out</button>
    </form>
    <form class="inline" method="post" th:action="@{/admin/reservations/{id}/status(id=${r.id})}" th:if="${r.status == 'CONFIRMED'}">
      <input type="hidden" name="next" value="NO_SHOW">
      <button class="btn btn-alt" type="submit">Mark no-show</button>
    </form>
  </div>

  <div class="card" th:if="${r.status == 'PENDING' or r.status == 'CONFIRMED'}">
    <h2 style="margin-top:0">Cancel booking</h2>
    <form class="form" method="post" th:action="@{/admin/reservations/{id}/status(id=${r.id})}">
      <input type="hidden" name="next" value="CANCELLED">
      <div><label for="reason">Reason</label><input id="reason" name="reason"></div>
      <div><button class="btn btn-danger" type="submit">Cancel booking</button></div>
    </form>
  </div>

  <p class="actions"><a th:href="@{/admin/reservations}">Back to reservations</a></p>
</main>
</body>
</html>
```

## hotel-web/src/main/resources/templates/admin/reservations.html

```html
<!doctype html>
<html lang="en" xmlns:th="http://www.thymeleaf.org">
<head th:replace="~{fragments :: head('Reservations')}"></head>
<body>
<div th:replace="~{fragments :: adminNav}"></div>
<main>
  <div th:replace="~{fragments :: flash}"></div>
  <h2>Reservations</h2>
  <form method="get" th:action="@{/admin/reservations}" class="card form" style="margin-bottom:12px">
    <div><label for="status">Filter by status</label>
      <select id="status" name="status">
        <option value="">All</option>
        <option th:each="s : ${T(java.util.List).of('PENDING','CONFIRMED','CHECKED_IN','CHECKED_OUT','CANCELLED','NO_SHOW')}"
                th:value="${s}" th:text="${s}" th:selected="${s == status}"></option>
      </select>
    </div>
    <div><button class="btn" type="submit">Show</button></div>
  </form>
  <div class="table-wrap">
    <table>
      <thead><tr><th>Confirmation</th><th>Guest</th><th>Rooms</th><th>Check-in</th><th>Check-out</th><th>Status</th></tr></thead>
      <tbody>
        <tr th:each="r : ${reservations}">
          <td><a th:href="@{/admin/reservations/{id}(id=${r.id})}" th:text="${r.confirmation_number}"></a></td>
          <td th:text="${r.guest}"></td>
          <td th:text="${r.rooms}"></td>
          <td th:text="${#dates.format(r.check_in_date, 'dd MMM yyyy')}"></td>
          <td th:text="${#dates.format(r.check_out_date, 'dd MMM yyyy')}"></td>
          <td><span class="badge" th:text="${r.status}"></span></td>
        </tr>
        <tr th:if="${#lists.isEmpty(reservations)}"><td colspan="6">No reservations</td></tr>
      </tbody>
    </table>
  </div>
</main>
</body>
</html>
```

## hotel-web/src/main/resources/templates/admin/room-edit.html

```html
<!doctype html>
<html lang="en" xmlns:th="http://www.thymeleaf.org">
<head th:replace="~{fragments :: head('Edit room')}"></head>
<body>
<div th:replace="~{fragments :: adminNav}"></div>
<main>
  <div th:replace="~{fragments :: flash}"></div>
  <h2 th:text="'Room ' + ${room.room_number}">Room</h2>
  <form class="card form" method="post" th:action="@{/admin/rooms/{id}/edit(id=${room.id})}">
    <div><label for="price">Price per night</label><input id="price" name="price" type="number" step="0.01" min="0" th:value="${room.price_per_night}" required></div>
    <div><label for="capacity">Guests</label><input id="capacity" name="capacity" type="number" min="1" max="10" th:value="${room.capacity}" required></div>
    <div><label for="bed">Bed setup</label><input id="bed" name="bed" th:value="${room.bed_configuration}"></div>
    <div style="grid-column: 1 / -1"><label for="description">Description</label><input id="description" name="description" th:value="${room.description}"></div>
    <div><button class="btn" type="submit">Save changes</button></div>
  </form>
  <p class="actions"><a th:href="@{/admin/rooms}">Back to rooms</a></p>
</main>
</body>
</html>
```

## hotel-web/src/main/resources/templates/admin/room-form.html

```html
<!doctype html>
<html lang="en" xmlns:th="http://www.thymeleaf.org">
<head th:replace="~{fragments :: head('Add room')}"></head>
<body>
<div th:replace="~{fragments :: adminNav}"></div>
<main>
  <div th:replace="~{fragments :: flash}"></div>
  <h2>Add new room</h2>
  <form class="card form" method="post" th:action="@{/admin/rooms/new}">
    <div><label for="roomNumber">Room number</label><input id="roomNumber" name="roomNumber" required></div>
    <div><label for="typeCode">Room type</label>
      <select id="typeCode" name="typeCode">
        <option th:each="t : ${types}" th:value="${t.code}" th:text="${t.name}"></option>
      </select>
    </div>
    <div><label for="floor">Floor</label><input id="floor" name="floor" type="number" min="0" max="60" value="1" required></div>
    <div><label for="capacity">Guests</label><input id="capacity" name="capacity" type="number" min="1" max="10" value="2" required></div>
    <div><label for="price">Price per night</label><input id="price" name="price" type="number" step="0.01" min="0" required></div>
    <div><label for="bed">Bed setup</label><input id="bed" name="bed"></div>
    <div style="grid-column: 1 / -1"><label for="description">Description</label><input id="description" name="description"></div>
    <div><button class="btn" type="submit">Add room</button></div>
  </form>
  <p class="actions"><a th:href="@{/admin/rooms}">Back to rooms</a></p>
</main>
</body>
</html>
```

## hotel-web/src/main/resources/templates/admin/rooms.html

```html
<!doctype html>
<html lang="en" xmlns:th="http://www.thymeleaf.org">
<head th:replace="~{fragments :: head('Rooms')}"></head>
<body>
<div th:replace="~{fragments :: adminNav}"></div>
<main>
  <div th:replace="~{fragments :: flash}"></div>
  <h2>Rooms</h2>
  <p class="actions"><a class="btn" th:href="@{/admin/rooms/new}">Add new room</a></p>
  <div class="table-wrap">
    <table>
      <thead><tr><th>Room</th><th>Floor</th><th>Type</th><th>Guests</th><th>Price / night</th><th>Status</th><th>Listed</th><th>Actions</th></tr></thead>
      <tbody>
        <tr th:each="r : ${rooms}">
          <td th:text="${r.room_number}"></td>
          <td th:text="${r.floor}"></td>
          <td th:text="${r.category}"></td>
          <td th:text="${r.capacity}"></td>
          <td th:text="${#numbers.formatDecimal(r.price_per_night, 1, 'COMMA', 2, 'POINT')}"></td>
          <td><span class="badge" th:text="${r.status}"></span></td>
          <td th:text="${r.active ? 'Yes' : 'No'}"></td>
          <td>
            <a th:href="@{/admin/rooms/{id}/edit(id=${r.id})}">Edit</a>
            <form class="inline" method="post" th:action="@{/admin/rooms/{id}/availability(id=${r.id})}">
              <select name="status" style="width:auto;display:inline-block">
                <option value="AVAILABLE" th:selected="${r.status == 'AVAILABLE'}">Available</option>
                <option value="MAINTENANCE" th:selected="${r.status == 'MAINTENANCE'}">Maintenance</option>
              </select>
              <button class="btn btn-alt" type="submit">Set</button>
            </form>
            <form class="inline" method="post" th:action="@{/admin/rooms/{id}/delete(id=${r.id})}">
              <button class="btn btn-danger" type="submit">Delete</button>
            </form>
          </td>
        </tr>
      </tbody>
    </table>
  </div>
</main>
</body>
</html>
```

## hotel-web/src/main/resources/templates/admin/room-types.html

```html
<!doctype html>
<html lang="en" xmlns:th="http://www.thymeleaf.org">
<head th:replace="~{fragments :: head('Room types')}"></head>
<body>
<div th:replace="~{fragments :: adminNav}"></div>
<main>
  <div th:replace="~{fragments :: flash}"></div>
  <h2>Room types</h2>
  <div class="table-wrap">
    <table>
      <thead><tr><th>Name</th><th>Code</th><th>Default price / night</th><th>Default guests</th><th>Description</th><th>Change</th></tr></thead>
      <tbody>
        <tr th:each="t : ${types}">
          <td th:text="${t.name}"></td>
          <td th:text="${t.code}"></td>
          <td th:text="${#numbers.formatDecimal(t.default_price, 1, 'COMMA', 2, 'POINT')}"></td>
          <td th:text="${t.default_capacity}"></td>
          <td th:text="${t.description}"></td>
          <td>
            <form method="post" th:action="@{/admin/room-types}" class="form" style="grid-template-columns:none">
              <input type="hidden" name="id" th:value="${t.id}">
              <input type="hidden" name="code" th:value="${t.code}">
              <input type="hidden" name="name" th:value="${t.name}">
              <input type="hidden" name="description" th:value="${t.description}">
              <input name="price" type="number" step="0.01" min="0" th:value="${t.default_price}" style="width:120px">
              <input name="capacity" type="number" min="1" max="10" th:value="${t.default_capacity}" style="width:70px">
              <button class="btn" type="submit">Save</button>
            </form>
          </td>
        </tr>
      </tbody>
    </table>
  </div>

  <h2>Add a room type</h2>
  <form class="card form" method="post" th:action="@{/admin/room-types}">
    <div><label for="newName">Name</label><input id="newName" name="name" required></div>
    <div><label for="newCode">Code (optional)</label><input id="newCode" name="code" placeholder="For example: FAMILY_SUITE"></div>
    <div><label for="newPrice">Default price / night</label><input id="newPrice" name="price" type="number" step="0.01" min="0" required></div>
    <div><label for="newCap">Default guests</label><input id="newCap" name="capacity" type="number" min="1" max="10" value="2" required></div>
    <div style="grid-column: 1 / -1"><label for="newDesc">Description</label><input id="newDesc" name="description"></div>
    <div><button class="btn" type="submit">Add room type</button></div>
  </form>
</main>
</body>
</html>
```

## hotel-web/src/main/resources/templates/admin/user.html

```html
<!doctype html>
<html lang="en" xmlns:th="http://www.thymeleaf.org">
<head th:replace="~{fragments :: head('User details')}"></head>
<body>
<div th:replace="~{fragments :: adminNav}"></div>
<main>
  <div th:replace="~{fragments :: flash}"></div>
  <h2 th:text="${u.full_name}">User</h2>
  <div class="card">
    <p><b>Username:</b> <span th:text="${u.username}"></span></p>
    <p><b>Email:</b> <span th:text="${u.email}"></span></p>
    <p><b>Role:</b> <span th:text="${u.role}"></span></p>
    <p><b>Status:</b> <span class="badge" th:text="${u.active ? 'Active' : 'Blocked'}"></span></p>
    <p><b>Registered:</b> <span th:text="${#temporals.format(u.created_at, 'dd MMM yyyy HH:mm')}"></span></p>
  </div>
  <h2>Block or unblock</h2>
  <div class="actions">
    <form class="inline" method="post" th:action="@{/admin/users/{id}/active(id=${u.id})}" th:if="${u.active}">
      <input type="hidden" name="active" value="false">
      <button class="btn btn-danger" type="submit">Block this user</button>
    </form>
    <form class="inline" method="post" th:action="@{/admin/users/{id}/active(id=${u.id})}" th:unless="${u.active}">
      <input type="hidden" name="active" value="true">
      <button class="btn" type="submit">Unblock this user</button>
    </form>
  </div>
  <p class="actions"><a th:href="@{/admin/users}">Back to users</a></p>
</main>
</body>
</html>
```

## hotel-web/src/main/resources/templates/admin/users.html

```html
<!doctype html>
<html lang="en" xmlns:th="http://www.thymeleaf.org">
<head th:replace="~{fragments :: head('Users')}"></head>
<body>
<div th:replace="~{fragments :: adminNav}"></div>
<main>
  <div th:replace="~{fragments :: flash}"></div>
  <h2>Users</h2>
  <form method="get" th:action="@{/admin/users}" class="card form" style="margin-bottom:12px">
    <div><label for="q">Search by name, username or email</label><input id="q" name="q" th:value="${q}"></div>
    <div><button class="btn" type="submit">Search</button></div>
  </form>
  <div class="table-wrap">
    <table>
      <thead><tr><th>Username</th><th>Full name</th><th>Email</th><th>Role</th><th>Active</th><th>Last sign-in</th></tr></thead>
      <tbody>
        <tr th:each="u : ${users}">
          <td><a th:href="@{/admin/users/{id}(id=${u.id})}" th:text="${u.username}"></a></td>
          <td th:text="${u.full_name}"></td>
          <td th:text="${u.email}"></td>
          <td th:text="${u.role}"></td>
          <td th:text="${u.active ? 'Yes' : 'Blocked'}"></td>
          <td th:text="${u.last_login_at == null ? 'Never' : #temporals.format(u.last_login_at, 'dd MMM yyyy HH:mm')}"></td>
        </tr>
        <tr th:if="${#lists.isEmpty(users)}"><td colspan="6">No users found</td></tr>
      </tbody>
    </table>
  </div>
</main>
</body>
</html>
```

## hotel-web/src/main/resources/templates/admin-login.html

```html
<!doctype html>
<html lang="en" xmlns:th="http://www.thymeleaf.org">
<head th:replace="~{fragments :: head('Administrator login')}"></head>
<body>
<div class="center">
  <form class="login" method="post" th:action="@{/admin-login}">
    <h1>Administrator login</h1>
    <p class="sub">For the hotel administrator only</p>
    <p class="error" th:if="${param.error}">Invalid username or password, or the account is locked.</p>
    <p class="error" th:if="${param.wrongportal}">This account is not an administrator. Use the customer login.</p>
    <p class="ok" th:if="${param.logout}">You have signed out.</p>
    <label for="username">Username</label>
    <input id="username" name="username" autocomplete="username" required>
    <label for="password">Password</label>
    <input id="password" name="password" type="password" autocomplete="current-password" required>
    <button class="btn" type="submit">Sign in</button>
    <p class="links"><a th:href="@{/}">Back to home</a></p>
  </form>
</div>
</body>
</html>
```

## hotel-web/src/main/resources/templates/fragments.html

```html
<!doctype html>
<html lang="en" xmlns:th="http://www.thymeleaf.org">
<head th:fragment="head(title)">
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title th:text="${title} + ' - Hotel Management'">Hotel Management</title>
<link rel="stylesheet" th:href="@{/style.css}">
</head>

<body>

<!-- Customer top bar -->
<div th:fragment="userNav" class="top">
  <h1><a href="/user" class="brand">Hotel Management</a></h1>
  <nav>
    <a th:href="@{/user}">Dashboard</a>
    <a th:href="@{/user/rooms}">Rooms</a>
    <a th:href="@{/user/search}">Search and book</a>
    <a th:href="@{/user/bookings}">My bookings</a>
    <a th:href="@{/user/payments}">Payments</a>
    <form th:action="@{/user/logout}" method="post" class="inline">
      <button type="submit">Sign out</button>
    </form>
  </nav>
</div>

<!-- Administrator top bar -->
<div th:fragment="adminNav" class="top admin">
  <h1><a href="/admin" class="brand">Hotel Management · Admin</a></h1>
  <nav>
    <a th:href="@{/admin}">Dashboard</a>
    <a th:href="@{/admin/rooms}">Rooms</a>
    <a th:href="@{/admin/reservations}">Reservations</a>
    <a th:href="@{/admin/users}">Users</a>
    <a th:href="@{/admin/payments}">Payments</a>
    <a th:href="@{/admin/hotel}">Hotel info</a>
    <a th:href="@{/admin/room-types}">Room types</a>
    <a th:href="@{/admin/account}">My account</a>
    <form th:action="@{/admin/logout}" method="post" class="inline">
      <button type="submit">Sign out</button>
    </form>
  </nav>
</div>

<!-- Success and error messages (flash attributes after a redirect) -->
<div th:fragment="flash">
  <p class="ok" th:if="${ok}" th:text="${ok}">Saved</p>
  <p class="error" th:if="${error}" th:text="${error}">Error</p>
</div>

</body>
</html>
```

## hotel-web/src/main/resources/templates/index.html

```html
<!doctype html>
<html lang="en" xmlns:th="http://www.thymeleaf.org">
<head th:replace="~{fragments :: head('Welcome')}"></head>
<body>
<div class="center">
  <div class="login" style="text-align:center">
    <h1>Hotel Management System</h1>
    <p class="sub">Rooms, bookings and payments</p>
    <a class="btn" th:href="@{/user-login}" style="display:block;text-decoration:none">Customer login</a>
    <a class="btn btn-alt" th:href="@{/user-register}" style="display:block;margin-top:10px;text-decoration:none">Create a customer account</a>
    <a class="btn btn-alt" th:href="@{/admin-login}" style="display:block;margin-top:10px;text-decoration:none">Administrator login</a>
  </div>
</div>
</body>
</html>
```

## hotel-web/src/main/resources/templates/user/booking.html

```html
<!doctype html>
<html lang="en" xmlns:th="http://www.thymeleaf.org">
<head th:replace="~{fragments :: head('Booking')}"></head>
<body>
<div th:replace="~{fragments :: userNav}"></div>
<main>
  <div th:replace="~{fragments :: flash}"></div>
  <h2 th:text="'Booking ' + ${b.confirmation_number}">Booking</h2>

  <div class="card">
    <p><b>Rooms:</b> <span th:text="${b.rooms}"></span></p>
    <p><b>Dates:</b>
      <span th:text="${#dates.format(b.check_in_date, 'dd MMM yyyy')}"></span> to
      <span th:text="${#dates.format(b.check_out_date, 'dd MMM yyyy')}"></span></p>
    <p><b>Status:</b> <span class="badge" th:text="${b.status}"></span></p>
    <p><b>Room charge:</b> <span th:text="${#numbers.formatDecimal(b.room_charge, 1, 'COMMA', 2, 'POINT')}"></span></p>
  </div>

  <div class="card" style="margin-top:16px" th:if="${bill != null}">
    <h2 style="margin-top:0">Bill</h2>
    <p><b>Invoice:</b> <span th:text="${bill.invoice_number}"></span> · <span class="badge" th:text="${bill.status}"></span></p>
    <p>Total: <span th:text="${#numbers.formatDecimal(bill.total_amount, 1, 'COMMA', 2, 'POINT')}"></span> ·
       Paid: <span th:text="${#numbers.formatDecimal(bill.paid_amount, 1, 'COMMA', 2, 'POINT')}"></span> ·
       Balance: <b th:text="${#numbers.formatDecimal(bill.balance_due, 1, 'COMMA', 2, 'POINT')}"></b></p>
  </div>

  <div class="card" style="margin-top:16px"
       th:if="${b.status == 'PENDING' or b.status == 'CONFIRMED'}">
    <h2 style="margin-top:0">Pay</h2>
    <p class="note">Payment is recorded on the hotel's system. No card is charged by this demo.</p>
    <form class="form" method="post" th:action="@{/user/bookings/{id}/pay(id=${b.id})}">
      <div><label for="amount">Amount</label><input id="amount" name="amount" type="number" step="0.01" min="0.01" required></div>
      <div><label for="cardLast4">Card last 4 digits</label><input id="cardLast4" name="cardLast4" maxlength="4" pattern="\d{4}" required></div>
      <div><button class="btn" type="submit">Pay now</button></div>
    </form>
  </div>

  <div class="card" style="margin-top:16px"
       th:if="${b.status == 'PENDING' or b.status == 'CONFIRMED'}">
    <h2 style="margin-top:0">Cancel booking</h2>
    <form class="form" method="post" th:action="@{/user/bookings/{id}/cancel(id=${b.id})}">
      <div><label for="reason">Reason (optional)</label><input id="reason" name="reason"></div>
      <div><button class="btn btn-danger" type="submit">Cancel this booking</button></div>
    </form>
  </div>

  <p class="actions"><a class="btn btn-alt" th:href="@{/user/bookings}">Back to my bookings</a></p>
</main>
</body>
</html>
```

## hotel-web/src/main/resources/templates/user/bookings.html

```html
<!doctype html>
<html lang="en" xmlns:th="http://www.thymeleaf.org">
<head th:replace="~{fragments :: head('My bookings')}"></head>
<body>
<div th:replace="~{fragments :: userNav}"></div>
<main>
  <div th:replace="~{fragments :: flash}"></div>
  <h2>My bookings</h2>
  <div class="table-wrap">
    <table>
      <thead><tr><th>Confirmation</th><th>Room</th><th>Check-in</th><th>Check-out</th><th>Guests</th><th>Status</th><th>Balance due</th></tr></thead>
      <tbody>
        <tr th:each="b : ${bookings}">
          <td><a th:href="@{/user/bookings/{id}(id=${b.id})}" th:text="${b.confirmation_number}"></a></td>
          <td th:text="${b.rooms}"></td>
          <td th:text="${#dates.format(b.check_in_date, 'dd MMM yyyy')}"></td>
          <td th:text="${#dates.format(b.check_out_date, 'dd MMM yyyy')}"></td>
          <td th:text="${b.adults}"></td>
          <td><span class="badge" th:text="${b.status}"></span></td>
          <td th:text="${b.balance_due == null ? '-' : #numbers.formatDecimal(b.balance_due, 1, 'COMMA', 2, 'POINT')}"></td>
        </tr>
        <tr th:if="${#lists.isEmpty(bookings)}"><td colspan="7">You have no bookings yet. <a th:href="@{/user/search}">Search and book a room</a>.</td></tr>
      </tbody>
    </table>
  </div>
</main>
</body>
</html>
```

## hotel-web/src/main/resources/templates/user/dashboard.html

```html
<!doctype html>
<html lang="en" xmlns:th="http://www.thymeleaf.org">
<head th:replace="~{fragments :: head('My account')}"></head>
<body>
<div th:replace="~{fragments :: userNav}"></div>
<main>
  <div th:replace="~{fragments :: flash}"></div>
  <div class="hero">
    <h2 th:text="'Welcome, ' + ${profile.full_name}">Welcome</h2>
    <p>Search for a room, book your stay and pay online.</p>
    <a class="btn" th:href="@{/user/search}">Search and book</a>
    <a class="btn btn-alt" th:href="@{/user/bookings}" style="margin-left:8px">My bookings</a>
  </div>

  <h2>My bookings</h2>
  <div class="table-wrap">
    <table>
      <thead><tr><th>Confirmation</th><th>Room</th><th>Check-in</th><th>Check-out</th><th>Status</th></tr></thead>
      <tbody>
        <tr th:each="b : ${bookings}">
          <td><a th:href="@{/user/bookings/{id}(id=${b.id})}" th:text="${b.confirmation_number}"></a></td>
          <td th:text="${b.rooms}"></td>
          <td th:text="${#dates.format(b.check_in_date, 'dd MMM yyyy')}"></td>
          <td th:text="${#dates.format(b.check_out_date, 'dd MMM yyyy')}"></td>
          <td><span class="badge" th:text="${b.status}"></span></td>
        </tr>
        <tr th:if="${#lists.isEmpty(bookings)}"><td colspan="5">You have no bookings yet.</td></tr>
      </tbody>
    </table>
  </div>
</main>
</body>
</html>
```

## hotel-web/src/main/resources/templates/user/payments.html

```html
<!doctype html>
<html lang="en" xmlns:th="http://www.thymeleaf.org">
<head th:replace="~{fragments :: head('My payments')}"></head>
<body>
<div th:replace="~{fragments :: userNav}"></div>
<main>
  <h2>My payments</h2>
  <div class="table-wrap">
    <table>
      <thead><tr><th>Date</th><th>Booking</th><th>Invoice</th><th>Amount</th><th>Method</th><th>Reference</th><th>Status</th></tr></thead>
      <tbody>
        <tr th:each="p : ${payments}">
          <td th:text="${#temporals.format(p.paid_at, 'dd MMM yyyy HH:mm')}"></td>
          <td th:text="${p.confirmation_number}"></td>
          <td th:text="${p.invoice_number}"></td>
          <td th:text="${#numbers.formatDecimal(p.amount, 1, 'COMMA', 2, 'POINT')}"></td>
          <td th:text="${p.method}"></td>
          <td th:text="${p.reference}"></td>
          <td><span class="badge" th:text="${p.status}"></span></td>
        </tr>
        <tr th:if="${#lists.isEmpty(payments)}"><td colspan="7">No payments yet.</td></tr>
      </tbody>
    </table>
  </div>
</main>
</body>
</html>
```

## hotel-web/src/main/resources/templates/user/rooms.html

```html
<!doctype html>
<html lang="en" xmlns:th="http://www.thymeleaf.org">
<head th:replace="~{fragments :: head('Rooms')}"></head>
<body>
<div th:replace="~{fragments :: userNav}"></div>
<main>
  <h2>All rooms</h2>
  <p class="note">Prices are per night. Availability for your dates is checked on the search page.</p>
  <div class="table-wrap">
    <table>
      <thead><tr><th>Room</th><th>Floor</th><th>Category</th><th>Beds</th><th>Guests</th><th>Price per night</th><th>Status</th></tr></thead>
      <tbody>
        <tr th:each="r : ${rooms}">
          <td th:text="${r.room_number}"></td>
          <td th:text="${r.floor}"></td>
          <td th:text="${r.category}"></td>
          <td th:text="${r.bed_configuration}"></td>
          <td th:text="${r.capacity}"></td>
          <td th:text="${#numbers.formatDecimal(r.price_per_night, 1, 'COMMA', 2, 'POINT')}"></td>
          <td><span class="badge" th:text="${#strings.capitalize(#strings.toLowerCase(r.status))}"></span></td>
        </tr>
      </tbody>
    </table>
  </div>
  <p class="actions"><a class="btn" th:href="@{/user/search}">Check availability and book</a></p>
</main>
</body>
</html>
```

## hotel-web/src/main/resources/templates/user/search.html

```html
<!doctype html>
<html lang="en" xmlns:th="http://www.thymeleaf.org">
<head th:replace="~{fragments :: head('Search and book')}"></head>
<body>
<div th:replace="~{fragments :: userNav}"></div>
<main>
  <div th:replace="~{fragments :: flash}"></div>
  <h2>Check availability</h2>
  <form class="card form" method="get" th:action="@{/user/search}">
    <div><label for="checkIn">Check-in</label><input type="date" id="checkIn" name="checkIn" th:value="${checkIn}" required></div>
    <div><label for="checkOut">Check-out</label><input type="date" id="checkOut" name="checkOut" th:value="${checkOut}" required></div>
    <div><label for="guests">Guests</label><input type="number" id="guests" name="guests" min="1" max="10" th:value="${guests}" required></div>
    <div><label for="category">Room type</label>
      <select id="category" name="category">
        <option value="">Any type</option>
        <option th:each="c : ${categories}" th:value="${c.code}" th:text="${c.name}" th:selected="${c.code == category}"></option>
      </select>
    </div>
    <div><button class="btn" type="submit">Search rooms</button></div>
  </form>

  <div th:if="${results != null}">
    <h2>Available rooms</h2>
    <p class="note" th:if="${#lists.isEmpty(results)}">No rooms are free for these dates. Try other dates or a different type.</p>
    <div class="table-wrap" th:unless="${#lists.isEmpty(results)}">
      <table>
        <thead><tr><th>Room</th><th>Type</th><th>Beds</th><th>Guests</th><th>Price per night</th><th></th></tr></thead>
        <tbody>
          <tr th:each="r : ${results}">
            <td th:text="${r.room_number}"></td>
            <td th:text="${r.category}"></td>
            <td th:text="${r.bed_configuration}"></td>
            <td th:text="${r.capacity}"></td>
            <td th:text="${#numbers.formatDecimal(r.price_per_night, 1, 'COMMA', 2, 'POINT')}"></td>
            <td>
              <form method="post" th:action="@{/user/book}" class="inline">
                <input type="hidden" name="roomId" th:value="${r.id}">
                <input type="hidden" name="checkIn" th:value="${checkIn}">
                <input type="hidden" name="checkOut" th:value="${checkOut}">
                <input type="hidden" name="guests" th:value="${guests}">
                <button class="btn" type="submit">Book this room</button>
              </form>
            </td>
          </tr>
        </tbody>
      </table>
    </div>
  </div>
</main>
</body>
</html>
```

## hotel-web/src/main/resources/templates/user-login.html

```html
<!doctype html>
<html lang="en" xmlns:th="http://www.thymeleaf.org">
<head th:replace="~{fragments :: head('Customer login')}"></head>
<body>
<div class="center">
  <form class="login" method="post" th:action="@{/user-login}">
    <h1>Customer login</h1>
    <p class="sub">Sign in to search rooms, book and pay</p>
    <p class="ok" th:if="${param.registered}">Account created. Please sign in.</p>
    <p class="error" th:if="${param.error}">Invalid username or password, or the account is locked.</p>
    <p class="error" th:if="${param.wrongportal}">This account is not a customer account. Use the administrator login.</p>
    <label for="username">Username</label>
    <input id="username" name="username" autocomplete="username" required>
    <label for="password">Password</label>
    <input id="password" name="password" type="password" autocomplete="current-password" required>
    <button class="btn" type="submit">Sign in</button>
    <p class="links">New here? <a th:href="@{/user-register}">Create an account</a><br><a th:href="@{/}">Back to home</a></p>
  </form>
</div>
</body>
</html>
```

## hotel-web/src/main/resources/templates/user-register.html

```html
<!doctype html>
<html lang="en" xmlns:th="http://www.thymeleaf.org">
<head th:replace="~{fragments :: head('Create account')}"></head>
<body>
<div class="center">
  <form class="login" method="post" th:action="@{/user-register}">
    <h1>Create an account</h1>
    <p class="sub">Register once, then search and book rooms online</p>
    <p class="error" th:if="${error}" th:text="${error}">Error</p>
    <label for="fullName">Full name</label>
    <input id="fullName" name="fullName" th:value="${fullName}" required>
    <label for="phone">Phone</label>
    <input id="phone" name="phone" th:value="${phone}" required>
    <label for="email">Email</label>
    <input id="email" name="email" type="email" th:value="${email}" required>
    <label for="username">Username</label>
    <input id="username" name="username" th:value="${username}" required>
    <label for="password">Password (at least 8 characters, with a letter and a digit)</label>
    <input id="password" name="password" type="password" autocomplete="new-password" required>
    <label for="confirm">Confirm password</label>
    <input id="confirm" name="confirm" type="password" autocomplete="new-password" required>
    <button class="btn" type="submit">Create account</button>
    <p class="links">Already registered? <a th:href="@{/user-login}">Sign in</a></p>
  </form>
</div>
</body>
</html>
```

## pom.xml

```xml
<?xml version="1.0" encoding="UTF-8"?>
<project xmlns="http://maven.apache.org/POM/4.0.0"
         xmlns:xsi="http://www.w3.org/2001/XMLSchema-instance"
         xsi:schemaLocation="http://maven.apache.org/POM/4.0.0 https://maven.apache.org/xsd/maven-4.0.0.xsd">
    <modelVersion>4.0.0</modelVersion>

    <groupId>com.hotelmanagement</groupId>
    <artifactId>hotel-management-system</artifactId>
    <version>1.0.0</version>
    <packaging>jar</packaging>
    <name>Hotel Management System</name>
    <description>Desktop hotel management application (JavaFX, MySQL, JDBC). OOP Lab CEP.</description>

    <properties>
        <maven.compiler.release>25</maven.compiler.release>
        <project.build.sourceEncoding>UTF-8</project.build.sourceEncoding>
        <javafx.version>25.0.5.1</javafx.version>
        <mainClass>com.hotelmanagement.Main</mainClass>
    </properties>

    <dependencies>
        <!-- JavaFX (UI, charts) -->
        <dependency>
            <groupId>org.openjfx</groupId>
            <artifactId>javafx-controls</artifactId>
            <version>${javafx.version}</version>
        </dependency>
        <dependency>
            <groupId>org.openjfx</groupId>
            <artifactId>javafx-fxml</artifactId>
            <version>${javafx.version}</version>
        </dependency>
        <!-- Native libraries for the runnable jar on Windows (javafx:run resolves these itself) -->
        <dependency>
            <groupId>org.openjfx</groupId>
            <artifactId>javafx-graphics</artifactId>
            <version>${javafx.version}</version>
            <classifier>win</classifier>
        </dependency>
        <dependency>
            <groupId>org.openjfx</groupId>
            <artifactId>javafx-base</artifactId>
            <version>${javafx.version}</version>
            <classifier>win</classifier>
        </dependency>
        <dependency>
            <groupId>org.openjfx</groupId>
            <artifactId>javafx-controls</artifactId>
            <version>${javafx.version}</version>
            <classifier>win</classifier>
        </dependency>
        <dependency>
            <groupId>org.openjfx</groupId>
            <artifactId>javafx-fxml</artifactId>
            <version>${javafx.version}</version>
            <classifier>win</classifier>
        </dependency>

        <!-- Database: JDBC driver and connection pool -->
        <dependency>
            <groupId>com.mysql</groupId>
            <artifactId>mysql-connector-j</artifactId>
            <version>8.4.0</version>
        </dependency>
        <dependency>
            <groupId>com.zaxxer</groupId>
            <artifactId>HikariCP</artifactId>
            <version>5.1.0</version>
        </dependency>

        <!-- Security: BCrypt password hashing -->
        <dependency>
            <groupId>org.mindrot</groupId>
            <artifactId>jbcrypt</artifactId>
            <version>0.4</version>
        </dependency>

        <!-- Reports: PDF export (OpenPDF, LGPL/MPL) -->
        <dependency>
            <groupId>com.github.librepdf</groupId>
            <artifactId>openpdf</artifactId>
            <version>1.3.30</version>
        </dependency>

        <!-- Testing -->
        <dependency>
            <groupId>org.junit.jupiter</groupId>
            <artifactId>junit-jupiter</artifactId>
            <version>5.10.2</version>
            <scope>test</scope>
        </dependency>
        <!-- GUI tests: drive the real JavaFX windows -->
        <dependency>
            <groupId>org.testfx</groupId>
            <artifactId>testfx-junit5</artifactId>
            <version>4.0.18</version>
            <scope>test</scope>
        </dependency>
        <dependency>
            <groupId>org.mockito</groupId>
            <artifactId>mockito-core</artifactId>
            <version>5.11.0</version>
            <scope>test</scope>
        </dependency>
    </dependencies>

    <build>
        <plugins>
            <plugin>
                <groupId>org.apache.maven.plugins</groupId>
                <artifactId>maven-compiler-plugin</artifactId>
                <version>3.14.1</version>
                <configuration>
                    <release>25</release>
                    <compilerArgs>
                        <arg>-Xlint:all</arg>
                    </compilerArgs>
                </configuration>
            </plugin>

            <plugin>
                <groupId>org.apache.maven.plugins</groupId>
                <artifactId>maven-surefire-plugin</artifactId>
                <version>3.6.1</version>
            </plugin>

            <!-- Run the app with: mvn javafx:run -->
            <plugin>
                <groupId>org.openjfx</groupId>
                <artifactId>javafx-maven-plugin</artifactId>
                <version>0.0.8</version>
                <configuration>
                    <mainClass>${mainClass}</mainClass>
                </configuration>
            </plugin>

            <!-- Build a runnable jar with all dependencies: mvn package -->
            <plugin>
                <groupId>org.apache.maven.plugins</groupId>
                <artifactId>maven-shade-plugin</artifactId>
                <version>3.5.3</version>
                <executions>
                    <execution>
                        <phase>package</phase>
                        <goals><goal>shade</goal></goals>
                        <configuration>
                            <transformers>
                                <transformer implementation="org.apache.maven.plugins.shade.resource.ManifestResourceTransformer">
                                    <!-- Launcher, not Main: the JavaFX launcher rejects an Application class in a plain jar -->
                                    <mainClass>com.hotelmanagement.Launcher</mainClass>
                                </transformer>
                            </transformers>
                            <filters>
                                <filter>
                                    <artifact>*:*</artifact>
                                    <excludes>
                                        <exclude>module-info.class</exclude>
                                        <exclude>META-INF/*.SF</exclude>
                                        <exclude>META-INF/*.DSA</exclude>
                                        <exclude>META-INF/*.RSA</exclude>
                                    </excludes>
                                </filter>
                            </filters>
                        </configuration>
                    </execution>
                </executions>
            </plugin>
        </plugins>
    </build>
</project>
```

## README.md

```markdown
# Hotel Management System

A hotel management system for rooms, reservations, check-in and check-out, billing, payments, housekeeping, restaurant, staff, inventory and reports.

The project has two parts that share one MySQL database:

| Part | Folder | Technology | Who uses it |
|------|--------|------------|-------------|
| Desktop application | `src\` | Java 25, JavaFX, JDBC | Hotel staff (reception, accounts, housekeeping, restaurant, manager, administrator) |
| Web application | `hotel-web\` | Java 25, Spring Boot 3.5, Spring Security, Thymeleaf | Customers (register, search, book, pay) and the administrator (admin panel) |

## Documentation

| Topic | Location |
|-------|----------|
| Requirements and planning | [docs/phase1](docs/phase1/Phase1_Requirements_and_Planning.md) |
| UML diagrams | [docs/uml](docs/uml/README.md) |
| Engineering decisions (ADRs) | [docs/adr](docs/adr/README.md) |
| Database schema, setup, demo data | [database/README.md](database/README.md) |
| Desktop setup and build | [docs/phase4](docs/phase4/Phase4_Setup_and_Verification.md) |
| Test and performance report | [docs/phase12](docs/phase12/Phase12_Test_Report.md) |
| Project report | [docs/phase13](docs/phase13/Project_Report.md) |
| Presentation outline | [docs/phase13](docs/phase13/Presentation_Outline.md) |
| Complete source code listing | [docs/FULL-SOURCE-CODE.md](docs/FULL-SOURCE-CODE.md) |

## Requirements

- JDK 25
- Maven 3.9 or newer
- MySQL 8.0 or 8.4 running locally (or on a server you can reach)

## Set up the database

Run these from the `database` folder, in order, as the MySQL root user:

```
mysql -u root -p < 01_schema.sql
mysql -u root -p < 02_reference_data.sql
mysql -u root -p < 03_sample_data.sql
mysql -u root -p < 04_web_extensions.sql
```

`04_web_extensions.sql` adds the customer role, the link between guests and customer accounts, and the hotel contact details used by the web application.

Create the application user described in `database/README.md`.

## Desktop application

1. Copy `db.properties.example` to `%USERPROFILE%\.hotel-management\db.properties` and fill in the database password.
2. Double-click **`Start Hotel Management.bat`**, or run `mvn javafx:run` in the project folder.
3. Sign in with a staff account from the demo list in `database/README.md`, for example `reception` / `Reception@123`.

## Web application

1. Copy `hotel-web\config\application.properties` (create it if missing) and set the database password:

   ```
   spring.datasource.password=your-database-password
   ```

   This file is git-ignored; never commit it.
2. Build the web application once: `mvn -f hotel-web package`
3. Double-click **`Start Web App.bat`**, or run `java -jar hotel-web\target\hotel-web-1.0.0.jar`.
4. Open **http://localhost:8080**.

### Two sign-in areas

- **Administrator login** (`/admin-login`): `admin` / `Admin@123`. Opens the admin panel: dashboard, rooms, reservations, users, payments, hotel information, room types, and password change.
- **Customer login** (`/user-login`): customers create an account on the home page (**Create a customer account**) and then sign in. The customer area lets them view and search rooms, check availability, book a room, view and cancel bookings, and pay.

Staff accounts from the desktop application cannot sign in to the web application; they use the customer or administrator login as their role allows (staff roles are refused on both web logins).

## Tests

- Desktop application: `mvn test` in the project folder (82 tests, including database and GUI tests).
- Web application: build and run with `mvn -f hotel-web package`, then test the sign-in flows in the browser.

## Project layout

```
src\main\java\com\hotelmanagement\   desktop application (ui, service, repository, model, security, report)
src\test\java\...                    desktop tests
hotel-web\src\main\java\com\hotelweb\   web application (config, security, service, web)
hotel-web\src\main\resources\        web pages (templates) and style.css
database\                            SQL scripts, 01 to 04
docs\                                documents, diagrams, decision records, screenshots
Start Hotel Management.bat           launcher for the desktop application
Start Web App.bat                    launcher for the web application
```

## Status

All planned phases are complete. The web application covers the customer and administrator flows listed above. Known limits are listed in [docs/phase13/Project_Report.md](docs/phase13/Project_Report.md) and the web notes below.

**Web application limits:** payment is recorded on the hotel system but no card is charged; refunds are not available online (a paid booking must be cancelled through the hotel); the web application runs on one computer until it is deployed to a server.
```

## src/main/java/com/hotelmanagement/config/DatabaseConfig.java

```java
package com.hotelmanagement.config;

import com.hotelmanagement.exception.DatabaseOperationException;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Immutable database connection settings.
 *
 * Credentials are read from a file outside the source tree (never committed):
 *   1. Path in the system property "hms.config" if set
 *   2. %USERPROFILE%\.hotel-management\db.properties
 *   3. Environment variables HMS_DB_URL, HMS_DB_USER, HMS_DB_PASSWORD
 *
 * Encapsulation: fields are private final, set only through the constructor,
 * and validated before the object exists.
 */
public final class DatabaseConfig {

    static final String KEY_URL = "db.url";
    static final String KEY_USER = "db.user";
    static final String KEY_PASSWORD = "db.password";

    private final String url;
    private final String user;
    private final String password;

    public DatabaseConfig(String url, String user, String password) {
        this.url = requireText(url, "db.url");
        this.user = requireText(user, "db.user");
        if (password == null) {
            throw new IllegalArgumentException("db.password must be set (may be empty only for local test DBs)");
        }
        this.password = password;
        if (!this.url.startsWith("jdbc:mysql://")) {
            throw new IllegalArgumentException("db.url must start with jdbc:mysql://");
        }
    }

    public String getUrl() {
        return url;
    }

    public String getUser() {
        return user;
    }

    public String getPassword() {
        return password;
    }

    /** Loads configuration using the lookup order documented on this class. */
    public static DatabaseConfig load() throws DatabaseOperationException {
        String override = System.getProperty("hms.config");
        if (override != null && !override.isBlank()) {
            return fromFile(Path.of(override));
        }

        Path defaultFile = defaultConfigFile();
        if (Files.exists(defaultFile)) {
            return fromFile(defaultFile);
        }

        String envUrl = System.getenv("HMS_DB_URL");
        if (envUrl != null && !envUrl.isBlank()) {
            return new DatabaseConfig(envUrl,
                    valueOrEmpty(System.getenv("HMS_DB_USER")),
                    valueOrEmpty(System.getenv("HMS_DB_PASSWORD")));
        }

        throw new DatabaseOperationException(
                "Database settings not found. Create " + defaultFile + " (see database/README.md).");
    }

    /** Reads a properties file. Package-private so tests can call it with a temp file. */
    static DatabaseConfig fromFile(Path file) throws DatabaseOperationException {
        Properties props = new Properties();
        try (InputStream in = Files.newInputStream(file)) {
            props.load(in);
        } catch (IOException e) {
            throw new DatabaseOperationException("Cannot read database settings file: " + file, e);
        }
        try {
            return new DatabaseConfig(
                    props.getProperty(KEY_URL),
                    props.getProperty(KEY_USER),
                    props.getProperty(KEY_PASSWORD));
        } catch (IllegalArgumentException e) {
            throw new DatabaseOperationException("Invalid database settings in " + file + ": " + e.getMessage(), e);
        }
    }

    static Path defaultConfigFile() {
        String home = System.getProperty("user.home");
        return Path.of(home, ".hotel-management", "db.properties");
    }

    private static String requireText(String value, String key) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(key + " must not be blank");
        }
        return value.trim();
    }

    private static String valueOrEmpty(String value) {
        return value == null ? "" : value;
    }

    /** Never print the password. */
    @Override
    public String toString() {
        return "DatabaseConfig[url=" + url + ", user=" + user + ", password=****]";
    }
}
```

## src/main/java/com/hotelmanagement/exception/AuthenticationException.java

```java
package com.hotelmanagement.exception;

/** Login failed: bad credentials, inactive or locked account, or expired session. */
public class AuthenticationException extends HotelException {
    private static final long serialVersionUID = 1L;

    public AuthenticationException(String message) {
        super(message);
    }
}
```

## src/main/java/com/hotelmanagement/exception/AuthorizationException.java

```java
package com.hotelmanagement.exception;

/** The signed-in user lacks the permission required for an action. */
public class AuthorizationException extends HotelException {
    private static final long serialVersionUID = 1L;

    public AuthorizationException(String message) {
        super(message);
    }
}
```

## src/main/java/com/hotelmanagement/exception/DatabaseOperationException.java

```java
package com.hotelmanagement.exception;

/**
 * Wraps any failure from the database layer (SQLException, pool exhaustion,
 * missing configuration). Repositories throw this so services and controllers
 * never depend on JDBC types (ADR-0003).
 */
public class DatabaseOperationException extends HotelException {

    private static final long serialVersionUID = 1L;

    public DatabaseOperationException(String message) {
        super(message);
    }

    public DatabaseOperationException(String message, Throwable cause) {
        super(message, cause);
    }
}
```

## src/main/java/com/hotelmanagement/exception/HotelException.java

```java
package com.hotelmanagement.exception;

/**
 * Base type for all domain and infrastructure errors in the application.
 * Catching HotelException lets a controller show one friendly message for any
 * known failure, while subclasses still carry the specific category.
 */
public abstract class HotelException extends Exception {

    private static final long serialVersionUID = 1L;

    protected HotelException(String message) {
        super(message);
    }

    protected HotelException(String message, Throwable cause) {
        super(message, cause);
    }

    /** Text that is safe to show to a user (no SQL, no stack trace). */
    public String userMessage() {
        return getMessage();
    }
}
```

## src/main/java/com/hotelmanagement/exception/InsufficientStockException.java

```java
package com.hotelmanagement.exception;

/** A stock-out would make quantity on hand negative. */
public class InsufficientStockException extends HotelException {
    private static final long serialVersionUID = 1L;

    public InsufficientStockException(String message) {
        super(message);
    }
}
```

## src/main/java/com/hotelmanagement/exception/InvalidReservationException.java

```java
package com.hotelmanagement.exception;

/** A reservation request or action is not allowed: bad dates, no rooms, wrong state. */
public class InvalidReservationException extends HotelException {
    private static final long serialVersionUID = 1L;

    public InvalidReservationException(String message) {
        super(message);
    }
}
```

## src/main/java/com/hotelmanagement/exception/InvalidRoomStatusTransitionException.java

```java
package com.hotelmanagement.exception;

/** A room status change is not in the allowed transition table (Phase 1, section 8.3). */
public class InvalidRoomStatusTransitionException extends HotelException {
    private static final long serialVersionUID = 1L;

    public InvalidRoomStatusTransitionException(String message) {
        super(message);
    }
}
```

## src/main/java/com/hotelmanagement/exception/PaymentFailedException.java

```java
package com.hotelmanagement.exception;

/** A payment or refund was rejected: invalid amount, exceeds balance, or missing reference. */
public class PaymentFailedException extends HotelException {
    private static final long serialVersionUID = 1L;

    public PaymentFailedException(String message) {
        super(message);
    }
}
```

## src/main/java/com/hotelmanagement/exception/RoomNotAvailableException.java

```java
package com.hotelmanagement.exception;

/** A requested room is already held for one or more nights in the requested range. */
public class RoomNotAvailableException extends HotelException {
    private static final long serialVersionUID = 1L;

    public RoomNotAvailableException(String message) {
        super(message);
    }

    public RoomNotAvailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
```

## src/main/java/com/hotelmanagement/exception/ValidationException.java

```java
package com.hotelmanagement.exception;

/** User input failed validation. The message names the field and the rule. */
public class ValidationException extends HotelException {
    private static final long serialVersionUID = 1L;

    public ValidationException(String message) {
        super(message);
    }
}
```

## src/main/java/com/hotelmanagement/Launcher.java

```java
package com.hotelmanagement;

/**
 * Plain entry point for the runnable jar. The JavaFX launcher refuses to start an Application
 * subclass directly from a jar on the classpath, so this class (which does not extend Application)
 * is the jar's main class and hands over to Main.
 */
public final class Launcher {

    private Launcher() {
    }

    public static void main(String[] args) {
        Main.main(args);
    }
}
```

## src/main/java/com/hotelmanagement/Main.java

```java
package com.hotelmanagement;

import com.hotelmanagement.repository.ConnectionManager;
import com.hotelmanagement.security.DemoAccountSeeder;
import com.hotelmanagement.service.AppServices;
import com.hotelmanagement.thread.MaintenanceScheduler;
import com.hotelmanagement.thread.TaskRunner;
import com.hotelmanagement.ui.LoginScreen;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.Label;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Application entry point. Start-up runs in three steps, none of which blocks the UI thread:
 *   1. Check the database and set up demo passwords (if placeholders are present).
 *   2. Show the sign-in screen.
 *   3. Start the background maintenance job (no-shows, overdue tasks).
 */
public class Main extends Application {

    private static final Logger LOG = Logger.getLogger(Main.class.getName());

    private final MaintenanceScheduler scheduler = new MaintenanceScheduler();

    public static void main(String[] args) {
        launch(args);
    }

    @Override
    public void start(Stage stage) {
        stage.setTitle("Hotel Management System");
        stage.setScene(startupScene("Connecting to the database..."));
        stage.show();

        TaskRunner.run(() -> {
            ConnectionManager.getInstance().isHealthy();
            return new DemoAccountSeeder(AppServices.get().hasher).seedIfNeeded();
        }, seeded -> {
            LOG.info("Demo accounts prepared: " + seeded);
            LoginScreen.show(stage);
            scheduler.start(message -> LOG.info(message));
        }, failure -> {
            LOG.log(Level.SEVERE, "Start-up failed", failure);
            stage.setScene(startupScene("Cannot reach the database. Check MySQL and "
                    + "%USERPROFILE%\\.hotel-management\\db.properties (see database/README.md)."));
        });
    }

    private static Scene startupScene(String message) {
        Label label = new Label(message);
        label.getStyleClass().add("status-label");
        label.setWrapText(true);
        VBox root = new VBox(label);
        root.setAlignment(Pos.CENTER);
        root.setPadding(new Insets(32));
        root.getStyleClass().add("login-root");
        Scene scene = new Scene(root, 960, 600);
        scene.getStylesheets().add(Main.class.getResource("/css/app.css").toExternalForm());
        return scene;
    }

    @Override
    public void stop() {
        scheduler.stop();
        TaskRunner.shutdown();
        ConnectionManager.shutdown();
        Platform.exit();
    }
}
```

## src/main/java/com/hotelmanagement/model/BaseEntity.java

```java
package com.hotelmanagement.model;

import java.time.LocalDateTime;
import java.util.Objects;

/**
 * Base for persisted entities. Identity is the database id: two entities with the
 * same id and class are equal. Unsaved entities have id 0.
 */
public abstract class BaseEntity {

    private long id;
    private LocalDateTime createdAt;

    protected BaseEntity() {
        this.createdAt = LocalDateTime.now();
    }

    public long getId() {
        return id;
    }

    /** Called by repositories after an insert, and when loading a row. */
    public void setId(long id) {
        this.id = id;
    }

    public LocalDateTime getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(LocalDateTime createdAt) {
        this.createdAt = Objects.requireNonNull(createdAt);
    }

    public boolean isNew() {
        return id == 0;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (o == null || getClass() != o.getClass()) {
            return false;
        }
        BaseEntity other = (BaseEntity) o;
        return !isNew() && id == other.id;
    }

    @Override
    public int hashCode() {
        return Long.hashCode(id);
    }
}
```

## src/main/java/com/hotelmanagement/model/billing/BankTransferPayment.java

```java
package com.hotelmanagement.model.billing;

import com.hotelmanagement.exception.PaymentFailedException;
import com.hotelmanagement.model.value.Money;

import java.time.LocalDateTime;

/** Bank transfers must carry the bank's reference so the payment can be matched to a statement. */
public final class BankTransferPayment extends Payment {

    public BankTransferPayment(long invoiceId, Money amount, String bankReference, LocalDateTime paidAt)
            throws PaymentFailedException {
        super(invoiceId, amount, bankReference, paidAt);
    }

    @Override
    public PaymentMethod getMethod() {
        return PaymentMethod.BANK_TRANSFER;
    }

    @Override
    protected String validateReference(String reference) throws PaymentFailedException {
        if (reference == null || reference.trim().length() < 6) {
            throw new PaymentFailedException("Bank transfers need the bank reference (at least 6 characters)");
        }
        return reference.trim();
    }
}
```

## src/main/java/com/hotelmanagement/model/billing/CardPayment.java

```java
package com.hotelmanagement.model.billing;

import com.hotelmanagement.exception.PaymentFailedException;
import com.hotelmanagement.model.value.Money;

import java.time.LocalDateTime;

/**
 * Card payments store only the transaction reference and the last four digits
 * of the card. Full card numbers are never accepted (PCI-style minimum).
 */
public final class CardPayment extends Payment {

    public CardPayment(long invoiceId, Money amount, String reference, LocalDateTime paidAt)
            throws PaymentFailedException {
        super(invoiceId, amount, reference, paidAt);
    }

    @Override
    public PaymentMethod getMethod() {
        return PaymentMethod.CARD;
    }

    @Override
    protected String validateReference(String reference) throws PaymentFailedException {
        if (reference == null || reference.isBlank()) {
            throw new PaymentFailedException("Card payments need a transaction reference or last four digits");
        }
        String ref = reference.trim();
        if (ref.matches("\\d{13,19}")) {
            throw new PaymentFailedException("Full card numbers must not be stored. Enter the last four digits only.");
        }
        return ref;
    }
}
```

## src/main/java/com/hotelmanagement/model/billing/CashPayment.java

```java
package com.hotelmanagement.model.billing;

import com.hotelmanagement.exception.PaymentFailedException;
import com.hotelmanagement.model.value.Money;

import java.time.LocalDateTime;

/** Cash needs no reference. A receipt number is optional. */
public final class CashPayment extends Payment {

    public CashPayment(long invoiceId, Money amount, String receiptNumber, LocalDateTime paidAt)
            throws PaymentFailedException {
        super(invoiceId, amount, receiptNumber, paidAt);
    }

    @Override
    public PaymentMethod getMethod() {
        return PaymentMethod.CASH;
    }

    @Override
    protected String validateReference(String reference) {
        return reference == null || reference.isBlank() ? null : reference.trim();
    }
}
```

## src/main/java/com/hotelmanagement/model/billing/Invoice.java

```java
package com.hotelmanagement.model.billing;

import com.hotelmanagement.exception.PaymentFailedException;
import com.hotelmanagement.model.BaseEntity;
import com.hotelmanagement.model.value.Money;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Invoice aggregate. Totals are calculated here from the items, the discount and the tax rate.
 * Paid and balance are kept in step with the payments (ADR-0005), and a payment
 * can never push the balance below zero.
 */
public class Invoice extends BaseEntity {

    private String invoiceNumber;
    private Long reservationId;
    private Long guestId;
    private final List<InvoiceItem> items = new ArrayList<>();
    private Money discount = Money.ZERO;
    private BigDecimal taxRate = BigDecimal.ZERO;   // percent, e.g. 10.00
    private Money paid = Money.ZERO;
    private InvoiceStatus status = InvoiceStatus.OPEN;

    public Invoice(String invoiceNumber, Long reservationId, Long guestId, BigDecimal taxRate) {
        this.invoiceNumber = invoiceNumber;
        this.reservationId = reservationId;
        this.guestId = guestId;
        setTaxRate(taxRate);
    }

    public String getInvoiceNumber() {
        return invoiceNumber;
    }

    public Long getReservationId() {
        return reservationId;
    }

    public Long getGuestId() {
        return guestId;
    }

    public InvoiceStatus getStatus() {
        return status;
    }

    public void setStatus(InvoiceStatus status) {
        this.status = status;
    }

    public List<InvoiceItem> getItems() {
        return Collections.unmodifiableList(items);
    }

    public void addItem(InvoiceItem item) {
        if (status == InvoiceStatus.PAID || status == InvoiceStatus.VOID) {
            throw new IllegalStateException("Cannot add charges to a " + status + " invoice");
        }
        items.add(item);
    }

    public Money getDiscount() {
        return discount;
    }

    public void setDiscount(Money discount) {
        if (discount == null || discount.isNegative()) {
            throw new IllegalArgumentException("Discount must be zero or more");
        }
        this.discount = discount;
    }

    public BigDecimal getTaxRate() {
        return taxRate;
    }

    public void setTaxRate(BigDecimal taxRate) {
        if (taxRate == null || taxRate.signum() < 0 || taxRate.compareTo(BigDecimal.valueOf(100)) > 0) {
            throw new IllegalArgumentException("Tax rate must be between 0 and 100 percent");
        }
        this.taxRate = taxRate;
    }

    public Money subtotal() {
        Money sum = Money.ZERO;
        for (InvoiceItem item : items) {
            sum = sum.add(item.lineTotal());
        }
        return sum;
    }

    public Money taxAmount() {
        Money taxable = subtotal().subtract(discount);
        if (taxable.isNegative()) {
            return Money.ZERO;
        }
        return taxable.percent(taxRate);
    }

    /** subtotal - discount + tax. The discount cannot exceed the subtotal. */
    public Money total() {
        Money afterDiscount = subtotal().subtract(discount);
        if (afterDiscount.isNegative()) {
            afterDiscount = Money.ZERO;
        }
        return afterDiscount.add(taxAmount());
    }

    public Money paidAmount() {
        return paid;
    }

    public void setPaidAmount(Money paid) {
        this.paid = paid;
    }

    public Money balanceDue() {
        Money balance = total().subtract(paid);
        return balance.isNegative() ? Money.ZERO : balance;
    }

    /** Applies a payment. Rejects amounts above the outstanding balance. */
    public void applyPayment(Money amount) throws PaymentFailedException {
        if (status == InvoiceStatus.VOID) {
            throw new PaymentFailedException("Invoice " + invoiceNumber + " is void");
        }
        if (amount == null || !amount.isPositive()) {
            throw new PaymentFailedException("Payment amount must be greater than zero");
        }
        if (amount.compareTo(balanceDue()) > 0) {
            throw new PaymentFailedException("Amount " + amount.format()
                    + " is more than the balance due " + balanceDue().format());
        }
        paid = paid.add(amount);
        refreshStatus();
    }

    /** Reduces the paid amount when a refund is processed. */
    public void applyRefund(Money amount) throws PaymentFailedException {
        if (amount == null || !amount.isPositive()) {
            throw new PaymentFailedException("Refund amount must be greater than zero");
        }
        if (amount.compareTo(paid) > 0) {
            throw new PaymentFailedException("Refund is more than the amount paid (" + paid.format() + ")");
        }
        paid = paid.subtract(amount);
        refreshStatus();
    }

    private void refreshStatus() {
        if (status == InvoiceStatus.VOID) {
            return;
        }
        if (balanceDue().isZero() && total().isPositive()) {
            status = InvoiceStatus.PAID;
        } else if (paid.isPositive()) {
            status = InvoiceStatus.PARTIALLY_PAID;
        } else {
            status = InvoiceStatus.OPEN;
        }
    }

    /** Used by repositories when the invoice number is assigned after the first save. */
    public void setInvoiceNumber(String invoiceNumber) {
        this.invoiceNumber = invoiceNumber;
    }
}
```

## src/main/java/com/hotelmanagement/model/billing/InvoiceItem.java

```java
package com.hotelmanagement.model.billing;

import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.value.Money;

/** One line on an invoice. The line total is derived, never typed in. */
public final class InvoiceItem {

    public enum Type { ROOM, SERVICE, RESTAURANT, ADJUSTMENT }

    private final Type type;
    private final String description;
    private final int quantity;
    private final Money unitPrice;
    private final Long roomId;
    private final Long restaurantOrderId;

    public InvoiceItem(Type type, String description, int quantity, Money unitPrice,
                       Long roomId, Long restaurantOrderId) throws ValidationException {
        if (type == null) {
            throw new ValidationException("Invoice item type is required");
        }
        if (description == null || description.isBlank()) {
            throw new ValidationException("Invoice item description is required");
        }
        if (quantity < 1) {
            throw new ValidationException("Quantity must be at least 1");
        }
        if (unitPrice == null || unitPrice.isNegative()) {
            throw new ValidationException("Unit price must be zero or more");
        }
        this.type = type;
        this.description = description.trim();
        this.quantity = quantity;
        this.unitPrice = unitPrice;
        this.roomId = roomId;
        this.restaurantOrderId = restaurantOrderId;
    }

    public Type getType() {
        return type;
    }

    public String getDescription() {
        return description;
    }

    public int getQuantity() {
        return quantity;
    }

    public Money getUnitPrice() {
        return unitPrice;
    }

    public Long getRoomId() {
        return roomId;
    }

    public Long getRestaurantOrderId() {
        return restaurantOrderId;
    }

    public Money lineTotal() {
        return unitPrice.multiply(quantity);
    }
}
```

## src/main/java/com/hotelmanagement/model/billing/InvoiceStatus.java

```java
package com.hotelmanagement.model.billing;

/** Invoice states. Codes match invoices.status in the database. */
public enum InvoiceStatus {
    OPEN,
    PARTIALLY_PAID,
    PAID,
    VOID
}
```

## src/main/java/com/hotelmanagement/model/billing/MobilePayment.java

```java
package com.hotelmanagement.model.billing;

import com.hotelmanagement.exception.PaymentFailedException;
import com.hotelmanagement.model.value.Money;

import java.time.LocalDateTime;

/** Mobile financial services need the provider's transaction ID. */
public final class MobilePayment extends Payment {

    public MobilePayment(long invoiceId, Money amount, String transactionId, LocalDateTime paidAt)
            throws PaymentFailedException {
        super(invoiceId, amount, transactionId, paidAt);
    }

    @Override
    public PaymentMethod getMethod() {
        return PaymentMethod.MOBILE_FINANCIAL;
    }

    @Override
    protected String validateReference(String reference) throws PaymentFailedException {
        if (reference == null || !reference.trim().matches("[A-Za-z0-9-]{6,30}")) {
            throw new PaymentFailedException(
                    "Mobile payments need the provider transaction ID (6 to 30 letters, digits or dashes)");
        }
        return reference.trim();
    }
}
```

## src/main/java/com/hotelmanagement/model/billing/Payment.java

```java
package com.hotelmanagement.model.billing;

import com.hotelmanagement.exception.PaymentFailedException;
import com.hotelmanagement.model.BaseEntity;
import com.hotelmanagement.model.contract.Payable;
import com.hotelmanagement.model.value.Money;

import java.time.LocalDateTime;

/**
 * Abstract payment (Phase 1, section 10). Shared rules (positive amount, timestamp,
 * the process template) live here. Each method supplies its own reference rule
 * through validateReference(), so the same process() call behaves differently per subclass.
 */
public abstract class Payment extends BaseEntity implements Payable {

    private final long invoiceId;
    private final Money amount;
    private final String reference;
    private final LocalDateTime paidAt;

    protected Payment(long invoiceId, Money amount, String reference, LocalDateTime paidAt)
            throws PaymentFailedException {
        if (invoiceId <= 0) {
            throw new PaymentFailedException("A payment must be linked to an invoice");
        }
        if (amount == null || !amount.isPositive()) {
            throw new PaymentFailedException("Payment amount must be greater than zero");
        }
        this.invoiceId = invoiceId;
        this.amount = amount;
        this.reference = validateReference(reference);
        this.paidAt = paidAt == null ? LocalDateTime.now() : paidAt;
    }

    /** The payment method this subclass implements. */
    public abstract PaymentMethod getMethod();

    /** Method-specific reference rule. Returns the normalised reference or throws. */
    protected abstract String validateReference(String reference) throws PaymentFailedException;

    /**
     * Template method: validates the payment before it is posted. Subclasses do not
     * override this; they only supply the reference rule above.
     */
    public final void process() throws PaymentFailedException {
        if (!amount.isPositive()) {
            throw new PaymentFailedException("Payment amount must be greater than zero");
        }
        if (getMethod() == null) {
            throw new PaymentFailedException("Payment method is required");
        }
    }

    public long getInvoiceId() {
        return invoiceId;
    }

    @Override
    public Money getAmount() {
        return amount;
    }

    public String getReference() {
        return reference;
    }

    public LocalDateTime getPaidAt() {
        return paidAt;
    }

    @Override
    public String describe() {
        return getMethod().getDisplayName() + " payment of " + amount.format()
                + (reference == null ? "" : " (ref " + reference + ")");
    }
}
```

## src/main/java/com/hotelmanagement/model/billing/PaymentFactory.java

```java
package com.hotelmanagement.model.billing;

import com.hotelmanagement.exception.PaymentFailedException;
import com.hotelmanagement.model.value.Money;

import java.time.LocalDateTime;

/** Creates the right Payment subclass from the method chosen on screen. */
public final class PaymentFactory {

    private PaymentFactory() {
    }

    public static Payment create(PaymentMethod method, long invoiceId, Money amount, String reference)
            throws PaymentFailedException {
        if (method == null) {
            throw new PaymentFailedException("Choose a payment method");
        }
        LocalDateTime now = LocalDateTime.now();
        return switch (method) {
            case CASH -> new CashPayment(invoiceId, amount, reference, now);
            case CARD -> new CardPayment(invoiceId, amount, reference, now);
            case BANK_TRANSFER -> new BankTransferPayment(invoiceId, amount, reference, now);
            case MOBILE_FINANCIAL -> new MobilePayment(invoiceId, amount, reference, now);
        };
    }
}
```

## src/main/java/com/hotelmanagement/model/billing/PaymentMethod.java

```java
package com.hotelmanagement.model.billing;

/** Payment methods from Phase 1 FR-07. Codes match payments.method in the database. */
public enum PaymentMethod {
    CASH("Cash"),
    CARD("Card"),
    BANK_TRANSFER("Bank Transfer"),
    MOBILE_FINANCIAL("Mobile Financial Services");

    private final String displayName;

    PaymentMethod(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }
}
```

## src/main/java/com/hotelmanagement/model/billing/Refund.java

```java
package com.hotelmanagement.model.billing;

import com.hotelmanagement.exception.PaymentFailedException;
import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.BaseEntity;
import com.hotelmanagement.model.value.Money;

import java.time.LocalDateTime;

/** A refund against one payment. A reason is mandatory (Phase 1, FR-07). */
public final class Refund extends BaseEntity {

    private final long paymentId;
    private final long invoiceId;
    private final Money amount;
    private final String reason;
    private final LocalDateTime refundedAt;

    public Refund(long paymentId, long invoiceId, Money amount, String reason) throws PaymentFailedException,
            ValidationException {
        if (amount == null || !amount.isPositive()) {
            throw new PaymentFailedException("Refund amount must be greater than zero");
        }
        if (reason == null || reason.isBlank()) {
            throw new ValidationException("A reason is required for a refund");
        }
        this.paymentId = paymentId;
        this.invoiceId = invoiceId;
        this.amount = amount;
        this.reason = reason.trim();
        this.refundedAt = LocalDateTime.now();
    }

    public long getPaymentId() {
        return paymentId;
    }

    public long getInvoiceId() {
        return invoiceId;
    }

    public Money getAmount() {
        return amount;
    }

    public String getReason() {
        return reason;
    }

    public LocalDateTime getRefundedAt() {
        return refundedAt;
    }
}
```

## src/main/java/com/hotelmanagement/model/contract/Authenticatable.java

```java
package com.hotelmanagement.model.contract;

/** Something that can sign in: a staff user. Implemented by User (and its role subclasses). */
public interface Authenticatable {

    String getUsername();

    boolean isActive();

    /** True when the account is locked after too many failed attempts. */
    boolean isLocked(java.time.LocalDateTime now);
}
```

## src/main/java/com/hotelmanagement/model/contract/Notifiable.java

```java
package com.hotelmanagement.model.contract;

/** Something that can receive a notification. Implemented by notification channels. */
public interface Notifiable {

    void notifyUser(String title, String message);
}
```

## src/main/java/com/hotelmanagement/model/contract/Payable.java

```java
package com.hotelmanagement.model.contract;

import com.hotelmanagement.model.value.Money;

/** Something that carries a monetary amount that settles an invoice. Implemented by Payment. */
public interface Payable {

    Money getAmount();

    /** Short description for receipts and audit entries. */
    String describe();
}
```

## src/main/java/com/hotelmanagement/model/contract/Reportable.java

```java
package com.hotelmanagement.model.contract;

/** Something that can appear in a report with a title and printable lines. */
public interface Reportable {

    String reportTitle();

    /** One printable line per row, comma-free text for CSV or PDF. */
    java.util.List<String> reportLines();
}
```

## src/main/java/com/hotelmanagement/model/contract/Searchable.java

```java
package com.hotelmanagement.model.contract;

import java.util.List;

/** Something that can be filtered by free text. Used by the reusable DataTable search box. */
public interface Searchable<T> {

    /** Returns items whose searchable fields contain the query, case-insensitively. */
    List<T> search(String query);
}
```

## src/main/java/com/hotelmanagement/model/operations/Employee.java

```java
package com.hotelmanagement.model.operations;

import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.BaseEntity;
import com.hotelmanagement.model.value.Money;

import java.time.LocalDate;

/** Staff record. Salary is visible only with the SALARY_VIEW permission (NFR-07). */
public final class Employee extends BaseEntity {

    public enum Status { ACTIVE, ON_LEAVE, TERMINATED }

    private final String fullName;
    private final String designation;
    private final String departmentName;
    private final Money monthlySalary;
    private final LocalDate joinedOn;
    private final Long userId;
    private Status status = Status.ACTIVE;

    public Employee(String fullName, String designation, String departmentName, Money monthlySalary,
                    LocalDate joinedOn, Long userId) throws ValidationException {
        if (fullName == null || fullName.isBlank()) {
            throw new ValidationException("Employee name is required");
        }
        if (designation == null || designation.isBlank()) {
            throw new ValidationException("Designation is required");
        }
        if (monthlySalary == null || monthlySalary.isNegative()) {
            throw new ValidationException("Monthly salary must be zero or more");
        }
        if (joinedOn == null) {
            throw new ValidationException("Joining date is required");
        }
        this.fullName = fullName.trim();
        this.designation = designation.trim();
        this.departmentName = departmentName;
        this.monthlySalary = monthlySalary;
        this.joinedOn = joinedOn;
        this.userId = userId;
    }

    public String getFullName() {
        return fullName;
    }

    public String getDesignation() {
        return designation;
    }

    public String getDepartmentName() {
        return departmentName;
    }

    public Money getMonthlySalary() {
        return monthlySalary;
    }

    public LocalDate getJoinedOn() {
        return joinedOn;
    }

    public Long getUserId() {
        return userId;
    }

    public Status getStatus() {
        return status;
    }

    public void setStatus(Status status) {
        this.status = status;
    }
}
```

## src/main/java/com/hotelmanagement/model/operations/Guest.java

```java
package com.hotelmanagement.model.operations;

import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.BaseEntity;
import com.hotelmanagement.model.contract.Searchable;

/** A guest profile. Identity document is optional, but if given it must be complete. */
public final class Guest extends BaseEntity {

    public enum IdType { PASSPORT, NID, DRIVING_LICENSE, OTHER }

    private String fullName;
    private String phone;
    private String email;
    private String address;
    private String nationality;
    private IdType idType;
    private String idNumber;

    public Guest(String fullName, String phone) throws ValidationException {
        setFullName(fullName);
        setPhone(phone);
    }

    public String getFullName() {
        return fullName;
    }

    public void setFullName(String fullName) throws ValidationException {
        if (fullName == null || fullName.isBlank() || fullName.length() > 120) {
            throw new ValidationException("Guest name is required (max 120 characters)");
        }
        this.fullName = fullName.trim();
    }

    public String getPhone() {
        return phone;
    }

    public void setPhone(String phone) throws ValidationException {
        if (phone == null || !phone.trim().matches("\\+?[0-9][0-9 -]{6,18}[0-9]")) {
            throw new ValidationException("Phone number must have 8 to 20 digits (spaces, dashes and + allowed)");
        }
        this.phone = phone.trim();
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) throws ValidationException {
        if (email == null || email.isBlank()) {
            this.email = null;
            return;
        }
        if (!email.trim().matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")) {
            throw new ValidationException("Email address is not valid");
        }
        this.email = email.trim();
    }

    public String getAddress() {
        return address;
    }

    public void setAddress(String address) {
        this.address = (address == null || address.isBlank()) ? null : address.trim();
    }

    public String getNationality() {
        return nationality;
    }

    public void setNationality(String nationality) {
        this.nationality = (nationality == null || nationality.isBlank()) ? null : nationality.trim();
    }

    public IdType getIdType() {
        return idType;
    }

    public String getIdNumber() {
        return idNumber;
    }

    /** Sets the ID document. Both parts are required together, or neither. */
    public void setIdentity(IdType type, String number) throws ValidationException {
        boolean hasNumber = number != null && !number.isBlank();
        if (type == null && !hasNumber) {
            this.idType = null;
            this.idNumber = null;
            return;
        }
        if (type == null || !hasNumber) {
            throw new ValidationException("Enter both the ID type and the ID number, or leave both empty");
        }
        this.idType = type;
        this.idNumber = number.trim();
    }

    public boolean hasVerifiedIdentity() {
        return idType != null && idNumber != null;
    }

    /** Used by repositories when loading a row. */
    public void restoreIdentity(IdType type, String number) {
        this.idType = type;
        this.idNumber = number;
    }

    @Override
    public String toString() {
        return fullName;
    }

    /** Matching used by the guest search box. */
    public static boolean matches(Guest g, String query) {
        if (query == null || query.isBlank()) {
            return true;
        }
        String q = query.toLowerCase();
        return g.fullName.toLowerCase().contains(q)
                || g.phone.contains(q)
                || (g.email != null && g.email.toLowerCase().contains(q))
                || (g.idNumber != null && g.idNumber.toLowerCase().contains(q));
    }
}
```

## src/main/java/com/hotelmanagement/model/operations/HousekeepingTask.java

```java
package com.hotelmanagement.model.operations;

import com.hotelmanagement.exception.InvalidReservationException;
import com.hotelmanagement.model.BaseEntity;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** A cleaning, inspection or turndown job for one room. */
public final class HousekeepingTask extends BaseEntity {

    public enum Type { CLEANING, INSPECTION, TURNDOWN }

    public enum Status { PENDING, IN_PROGRESS, DONE, CANCELLED }

    private final long roomId;
    private final Type type;
    private final LocalDate scheduledDate;
    private Long assignedEmployeeId;
    private Status status = Status.PENDING;
    private LocalDateTime startedAt;
    private LocalDateTime completedAt;
    private String notes;

    public HousekeepingTask(long roomId, Type type, LocalDate scheduledDate) {
        this.roomId = roomId;
        this.type = type;
        this.scheduledDate = scheduledDate;
    }

    public long getRoomId() {
        return roomId;
    }

    public Type getType() {
        return type;
    }

    public LocalDate getScheduledDate() {
        return scheduledDate;
    }

    public Long getAssignedEmployeeId() {
        return assignedEmployeeId;
    }

    public void assignTo(Long employeeId) {
        this.assignedEmployeeId = employeeId;
    }

    public Status getStatus() {
        return status;
    }

    public void start(LocalDateTime now) throws InvalidReservationException {
        if (status != Status.PENDING) {
            throw new InvalidReservationException("Only a pending task can be started (status is " + status + ")");
        }
        status = Status.IN_PROGRESS;
        startedAt = now;
    }

    public void complete(LocalDateTime now) throws InvalidReservationException {
        if (status != Status.IN_PROGRESS && status != Status.PENDING) {
            throw new InvalidReservationException("Task is already " + status);
        }
        status = Status.DONE;
        completedAt = now;
    }

    public void cancel() throws InvalidReservationException {
        if (status == Status.DONE) {
            throw new InvalidReservationException("A completed task cannot be cancelled");
        }
        status = Status.CANCELLED;
    }

    public void restoreStatus(Status status) {
        this.status = status;
    }

    public LocalDateTime getStartedAt() {
        return startedAt;
    }

    public LocalDateTime getCompletedAt() {
        return completedAt;
    }

    public String getNotes() {
        return notes;
    }

    public void setNotes(String notes) {
        this.notes = (notes == null || notes.isBlank()) ? null : notes.trim();
    }
}
```

## src/main/java/com/hotelmanagement/model/operations/InventoryItem.java

```java
package com.hotelmanagement.model.operations;

import com.hotelmanagement.exception.InsufficientStockException;
import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.BaseEntity;
import com.hotelmanagement.model.value.Money;

/**
 * A stock item. Quantity on hand can never go negative (checked here and by the
 * database constraint ck_inv_quantity). Low stock is when quantity is at or below the reorder level.
 */
public final class InventoryItem extends BaseEntity {

    private final String sku;
    private final String name;
    private final String unit;
    private int quantityOnHand;
    private final int reorderLevel;
    private final Money unitCost;

    public InventoryItem(String sku, String name, String unit, int quantityOnHand, int reorderLevel, Money unitCost)
            throws ValidationException {
        if (sku == null || !sku.matches("[A-Z0-9-]{3,30}")) {
            throw new ValidationException("SKU must be 3 to 30 uppercase letters, digits or dashes");
        }
        if (name == null || name.isBlank()) {
            throw new ValidationException("Item name is required");
        }
        if (quantityOnHand < 0 || reorderLevel < 0) {
            throw new ValidationException("Quantities cannot be negative");
        }
        this.sku = sku;
        this.name = name.trim();
        this.unit = unit == null || unit.isBlank() ? "piece" : unit.trim();
        this.quantityOnHand = quantityOnHand;
        this.reorderLevel = reorderLevel;
        this.unitCost = unitCost == null ? Money.ZERO : unitCost;
    }

    public String getSku() {
        return sku;
    }

    public String getName() {
        return name;
    }

    public String getUnit() {
        return unit;
    }

    public int getQuantityOnHand() {
        return quantityOnHand;
    }

    public int getReorderLevel() {
        return reorderLevel;
    }

    public Money getUnitCost() {
        return unitCost;
    }

    public boolean isLowStock() {
        return quantityOnHand <= reorderLevel;
    }

    public void stockIn(int quantity) throws ValidationException {
        if (quantity < 1) {
            throw new ValidationException("Quantity received must be at least 1");
        }
        quantityOnHand += quantity;
    }

    public void stockOut(int quantity) throws InsufficientStockException, ValidationException {
        if (quantity < 1) {
            throw new ValidationException("Quantity issued must be at least 1");
        }
        if (quantity > quantityOnHand) {
            throw new InsufficientStockException("Only " + quantityOnHand + " " + unit + "(s) of " + name + " in stock");
        }
        quantityOnHand -= quantity;
    }
}
```

## src/main/java/com/hotelmanagement/model/operations/MaintenanceRequest.java

```java
package com.hotelmanagement.model.operations;

import com.hotelmanagement.exception.InvalidReservationException;
import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.BaseEntity;

import java.time.LocalDateTime;

/** A fault reported against a room. URGENT requests take the room out of service. */
public final class MaintenanceRequest extends BaseEntity {

    public enum Priority { LOW, MEDIUM, HIGH, URGENT }

    public enum Status { OPEN, IN_PROGRESS, RESOLVED }

    private final long roomId;
    private final Priority priority;
    private final String description;
    private Status status = Status.OPEN;
    private LocalDateTime resolvedAt;

    public MaintenanceRequest(long roomId, Priority priority, String description) throws ValidationException {
        if (priority == null) {
            throw new ValidationException("Priority is required");
        }
        if (description == null || description.isBlank() || description.length() > 500) {
            throw new ValidationException("Describe the problem (1 to 500 characters)");
        }
        this.roomId = roomId;
        this.priority = priority;
        this.description = description.trim();
    }

    public long getRoomId() {
        return roomId;
    }

    public Priority getPriority() {
        return priority;
    }

    public String getDescription() {
        return description;
    }

    public Status getStatus() {
        return status;
    }

    public void restoreStatus(Status status) {
        this.status = status;
    }

    public void startWork() throws InvalidReservationException {
        if (status != Status.OPEN) {
            throw new InvalidReservationException("Only an open request can be started");
        }
        status = Status.IN_PROGRESS;
    }

    public void resolve(LocalDateTime now) throws InvalidReservationException {
        if (status == Status.RESOLVED) {
            throw new InvalidReservationException("Request is already resolved");
        }
        status = Status.RESOLVED;
        resolvedAt = now;
    }

    public LocalDateTime getResolvedAt() {
        return resolvedAt;
    }
}
```

## src/main/java/com/hotelmanagement/model/operations/Reservation.java

```java
package com.hotelmanagement.model.operations;

import com.hotelmanagement.exception.InvalidReservationException;
import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.BaseEntity;
import com.hotelmanagement.model.value.DateRange;
import com.hotelmanagement.model.value.Money;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Reservation aggregate: one guest, one date range, one or more rooms.
 * Owns its status transitions (ReservationStatus.canMoveTo) and its discount rules.
 */
public final class Reservation extends BaseEntity {

    public enum DiscountType { NONE, PERCENT, FIXED }

    /** A room held by this reservation, with the rate locked at booking time. */
    public record RoomLine(long roomId, String roomNumber, Money nightlyRate) {
    }

    private final String confirmationNumber;
    private final long guestId;
    private DateRange stay;
    private ReservationStatus status = ReservationStatus.CONFIRMED;
    private int adults = 1;
    private int children;
    private DiscountType discountType = DiscountType.NONE;
    private BigDecimal discountValue = BigDecimal.ZERO;
    private String specialRequests;
    private String cancellationReason;
    private final List<RoomLine> rooms = new ArrayList<>();

    public Reservation(String confirmationNumber, long guestId, DateRange stay) {
        this.confirmationNumber = confirmationNumber;
        this.guestId = guestId;
        this.stay = stay;
    }

    public String getConfirmationNumber() {
        return confirmationNumber;
    }

    public long getGuestId() {
        return guestId;
    }

    public DateRange getStay() {
        return stay;
    }

    /** Changes dates. Allowed only before check-in. */
    public void changeStay(DateRange newStay) throws InvalidReservationException {
        if (status != ReservationStatus.PENDING && status != ReservationStatus.CONFIRMED) {
            throw new InvalidReservationException("Dates can only be changed before check-in (status is " + status + ")");
        }
        this.stay = newStay;
    }

    public ReservationStatus getStatus() {
        return status;
    }

    public void moveTo(ReservationStatus next) throws InvalidReservationException {
        if (!status.canMoveTo(next)) {
            throw new InvalidReservationException("A reservation cannot move from " + status + " to " + next);
        }
        this.status = next;
    }

    /** Loads a status from the database without transition checks. */
    public void restoreStatus(ReservationStatus status) {
        this.status = status;
    }

    public void cancel(String reason) throws InvalidReservationException, ValidationException {
        if (reason == null || reason.isBlank()) {
            throw new ValidationException("A cancellation reason is required");
        }
        moveTo(ReservationStatus.CANCELLED);
        this.cancellationReason = reason.trim();
    }

    public int getAdults() {
        return adults;
    }

    public void setGuests(int adults, int children) throws ValidationException {
        if (adults < 1 || adults > 20 || children < 0 || children > 20) {
            throw new ValidationException("Adults must be 1 to 20 and children 0 to 20");
        }
        this.adults = adults;
        this.children = children;
    }

    public int getChildren() {
        return children;
    }

    public DiscountType getDiscountType() {
        return discountType;
    }

    public BigDecimal getDiscountValue() {
        return discountValue;
    }

    /** Discount as a percentage (0 to 100) or a fixed amount, applied to the room charge. */
    public void setDiscount(DiscountType type, BigDecimal value) throws ValidationException {
        if (type == null || value == null || value.signum() < 0) {
            throw new ValidationException("Discount must be a type and a value of zero or more");
        }
        if (type == DiscountType.PERCENT && value.compareTo(BigDecimal.valueOf(100)) > 0) {
            throw new ValidationException("A percentage discount cannot exceed 100");
        }
        this.discountType = type;
        this.discountValue = value;
    }

    /** Discount in money for a given room charge. Never more than the charge itself. */
    public Money discountFor(Money roomCharge) {
        Money discount = switch (discountType) {
            case NONE -> Money.ZERO;
            case PERCENT -> roomCharge.percent(discountValue);
            case FIXED -> Money.of(discountValue);
        };
        return discount.compareTo(roomCharge) > 0 ? roomCharge : discount;
    }

    public String getSpecialRequests() {
        return specialRequests;
    }

    public void setSpecialRequests(String specialRequests) throws ValidationException {
        if (specialRequests != null && specialRequests.length() > 500) {
            throw new ValidationException("Special requests must be 500 characters or fewer");
        }
        this.specialRequests = (specialRequests == null || specialRequests.isBlank()) ? null : specialRequests.trim();
    }

    public String getCancellationReason() {
        return cancellationReason;
    }

    public void setCancellationReason(String cancellationReason) {
        this.cancellationReason = cancellationReason;
    }

    public List<RoomLine> getRooms() {
        return Collections.unmodifiableList(rooms);
    }

    public void addRoom(RoomLine line) throws InvalidReservationException {
        for (RoomLine existing : rooms) {
            if (existing.roomId() == line.roomId()) {
                throw new InvalidReservationException("Room " + line.roomNumber() + " is already in this booking");
            }
        }
        rooms.add(line);
    }

    /** Used by repositories when loading rooms. */
    public void restoreRooms(List<RoomLine> lines) {
        rooms.clear();
        rooms.addAll(lines);
    }

    /** Room charge before discount and tax: nights x sum of nightly rates. */
    public Money roomCharge() {
        Money perNight = Money.ZERO;
        for (RoomLine line : rooms) {
            perNight = perNight.add(line.nightlyRate());
        }
        return perNight.multiply(stay.nights());
    }

    /** Estimate shown at booking time (tax is added at invoice time). */
    public Money estimateBeforeTax() {
        Money charge = roomCharge();
        return charge.subtract(discountFor(charge));
    }

    public boolean holdsNights() {
        return status.isActive() || status == ReservationStatus.CHECKED_OUT;
    }
}
```

## src/main/java/com/hotelmanagement/model/operations/ReservationStatus.java

```java
package com.hotelmanagement.model.operations;

import java.util.EnumSet;
import java.util.Set;

/** Reservation lifecycle. Codes match reservations.status in the database. */
public enum ReservationStatus {
    PENDING,
    CONFIRMED,
    CHECKED_IN,
    CHECKED_OUT,
    CANCELLED,
    NO_SHOW;

    private static final Set<ReservationStatus> ACTIVE =
            EnumSet.of(PENDING, CONFIRMED, CHECKED_IN);

    /** Active reservations hold their room-nights and block other bookings. */
    public boolean isActive() {
        return ACTIVE.contains(this);
    }

    /** Allowed moves: CONFIRMED to CHECKED_IN or CANCELLED or NO_SHOW; CHECKED_IN to CHECKED_OUT. */
    public boolean canMoveTo(ReservationStatus next) {
        switch (this) {
            case PENDING:
                return next == CONFIRMED || next == CANCELLED;
            case CONFIRMED:
                return next == CHECKED_IN || next == CANCELLED || next == NO_SHOW;
            case CHECKED_IN:
                return next == CHECKED_OUT;
            default:
                return false;
        }
    }
}
```

## src/main/java/com/hotelmanagement/model/operations/RestaurantOrder.java

```java
package com.hotelmanagement.model.operations;

import com.hotelmanagement.exception.InvalidReservationException;
import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.BaseEntity;
import com.hotelmanagement.model.value.Money;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * A restaurant order for a room (room service) or a table. Lines keep the name and
 * price at the time of ordering, so later menu changes do not alter past bills.
 */
public final class RestaurantOrder extends BaseEntity {

    public enum Status { PLACED, PREPARING, SERVED, CANCELLED }

    /** One line of an order. */
    public record Line(long menuItemId, String name, int quantity, Money unitPrice) {
        public Line {
            if (quantity < 1) {
                throw new IllegalArgumentException("Quantity must be at least 1");
            }
        }

        public Money total() {
            return unitPrice.multiply(quantity);
        }
    }

    private final String orderNumber;
    private final Long roomId;
    private final String tableLabel;
    private final List<Line> lines = new ArrayList<>();
    private Status status = Status.PLACED;
    private boolean postedToInvoice;

    public RestaurantOrder(String orderNumber, Long roomId, String tableLabel) throws ValidationException {
        if (roomId == null && (tableLabel == null || tableLabel.isBlank())) {
            throw new ValidationException("An order needs a room or a table");
        }
        this.orderNumber = orderNumber;
        this.roomId = roomId;
        this.tableLabel = tableLabel;
    }

    public String getOrderNumber() {
        return orderNumber;
    }

    public Long getRoomId() {
        return roomId;
    }

    public String getTableLabel() {
        return tableLabel;
    }

    public Status getStatus() {
        return status;
    }

    public void restoreStatus(Status status) {
        this.status = status;
    }

    public void addLine(Line line) throws InvalidReservationException {
        if (status == Status.CANCELLED || status == Status.SERVED) {
            throw new InvalidReservationException("Items cannot be added to a " + status.name().toLowerCase() + " order");
        }
        lines.add(line);
    }

    public List<Line> getLines() {
        return Collections.unmodifiableList(lines);
    }

    public void restoreLines(List<Line> loaded) {
        lines.clear();
        lines.addAll(loaded);
    }

    public Money total() {
        Money sum = Money.ZERO;
        for (Line line : lines) {
            sum = sum.add(line.total());
        }
        return sum;
    }

    public void advance(Status next) throws InvalidReservationException {
        boolean ok = switch (status) {
            case PLACED -> next == Status.PREPARING || next == Status.CANCELLED;
            case PREPARING -> next == Status.SERVED || next == Status.CANCELLED;
            default -> false;
        };
        if (!ok) {
            throw new InvalidReservationException("Order cannot move from " + status + " to " + next);
        }
        status = next;
    }

    public boolean isPostedToInvoice() {
        return postedToInvoice;
    }

    public void markPosted() {
        this.postedToInvoice = true;
    }

    public void restorePosted(boolean posted) {
        this.postedToInvoice = posted;
    }
}
```

## src/main/java/com/hotelmanagement/model/Permission.java

```java
package com.hotelmanagement.model;

/**
 * Every permission checked by the application. Codes match permissions.code in
 * the database (02_reference_data.sql). AuthorizationService checks these.
 */
public enum Permission {
    USER_MANAGE,
    SETTINGS_MANAGE,
    SETTINGS_VIEW,
    DASHBOARD_VIEW,
    ROOM_VIEW,
    ROOM_MANAGE,
    ROOM_STATUS_UPDATE,
    GUEST_VIEW,
    GUEST_MANAGE,
    RESERVATION_VIEW,
    RESERVATION_MANAGE,
    CHECKIN_CHECKOUT,
    INVOICE_VIEW,
    INVOICE_MANAGE,
    PAYMENT_MANAGE,
    REFUND_MANAGE,
    FINANCE_VIEW,
    HOUSEKEEPING_MANAGE,
    HOUSEKEEPING_OWN,
    MAINTENANCE_REPORT,
    MAINTENANCE_MANAGE,
    MENU_MANAGE,
    RESTAURANT_ORDER,
    STAFF_MANAGE,
    SALARY_VIEW,
    INVENTORY_MANAGE,
    REPORT_VIEW,
    REPORT_EXPORT,
    AUDIT_VIEW
}
```

## src/main/java/com/hotelmanagement/model/Role.java

```java
package com.hotelmanagement.model;

/** The six roles from Phase 1 section 7. Codes match roles.code in the database. */
public enum Role {
    ADMIN("Administrator"),
    MANAGER("Manager"),
    RECEPTIONIST("Receptionist"),
    ACCOUNTANT("Accountant"),
    HOUSEKEEPING("Housekeeping Staff"),
    RESTAURANT("Restaurant Staff"),
    CUSTOMER("Customer");

    private final String displayName;

    Role(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }

    public static Role fromCode(String code) {
        for (Role r : values()) {
            if (r.name().equals(code)) {
                return r;
            }
        }
        throw new IllegalArgumentException("Unknown role code: " + code);
    }
}
```

## src/main/java/com/hotelmanagement/model/room/DeluxeRoom.java

```java
package com.hotelmanagement.model.room;

import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.value.Money;

public final class DeluxeRoom extends Room {

    public DeluxeRoom(String roomNumber, int floor, Money price) throws ValidationException {
        super(roomNumber, floor, price);
    }

    @Override
    public RoomCategory getCategory() {
        return RoomCategory.DELUXE;
    }

    @Override
    protected String defaultBedConfiguration() {
        return "Queen";
    }
}
```

## src/main/java/com/hotelmanagement/model/room/ExecutiveRoom.java

```java
package com.hotelmanagement.model.room;

import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.value.Money;

public final class ExecutiveRoom extends Room {

    public ExecutiveRoom(String roomNumber, int floor, Money price) throws ValidationException {
        super(roomNumber, floor, price);
    }

    @Override
    public RoomCategory getCategory() {
        return RoomCategory.EXECUTIVE;
    }

    @Override
    protected String defaultBedConfiguration() {
        return "King";
    }
}
```

## src/main/java/com/hotelmanagement/model/room/PresidentialSuite.java

```java
package com.hotelmanagement.model.room;

import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.value.Money;

public final class PresidentialSuite extends Room {

    public PresidentialSuite(String roomNumber, int floor, Money price) throws ValidationException {
        super(roomNumber, floor, price);
    }

    @Override
    public RoomCategory getCategory() {
        return RoomCategory.PRESIDENTIAL_SUITE;
    }

    @Override
    protected String defaultBedConfiguration() {
        return "King + living room";
    }
}
```

## src/main/java/com/hotelmanagement/model/room/Room.java

```java
package com.hotelmanagement.model.room;

import com.hotelmanagement.exception.InvalidRoomStatusTransitionException;
import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.BaseEntity;
import com.hotelmanagement.model.value.Money;

/**
 * Abstract room. Each category has a subclass (Standard, Deluxe, ... Presidential Suite)
 * that supplies its category and default bed setup. Status changes are validated
 * here, so no caller can skip the transition rules (Phase 1, section 8.3).
 */
public abstract class Room extends BaseEntity {

    private String roomNumber;
    private int floor;
    private int capacity;
    private String bedConfiguration;
    private Money pricePerNight;
    private RoomStatus status = RoomStatus.AVAILABLE;
    private boolean active = true;
    private String description;
    private java.util.List<String> amenities = new java.util.ArrayList<>();

    protected Room(String roomNumber, int floor, Money pricePerNight) throws ValidationException {
        setRoomNumber(roomNumber);
        setFloor(floor);
        setPricePerNight(pricePerNight);
        this.capacity = 2;
        this.bedConfiguration = defaultBedConfiguration();
    }

    /** Category this subclass represents. */
    public abstract RoomCategory getCategory();

    /** Bed setup used when the staff member does not enter one. */
    protected abstract String defaultBedConfiguration();

    public String getRoomNumber() {
        return roomNumber;
    }

    public void setRoomNumber(String roomNumber) throws ValidationException {
        if (roomNumber == null || !roomNumber.matches("\\d{3,4}")) {
            throw new ValidationException("Room number must be 3 or 4 digits, for example 101 or 1204");
        }
        this.roomNumber = roomNumber;
    }

    public int getFloor() {
        return floor;
    }

    public void setFloor(int floor) throws ValidationException {
        if (floor < 0 || floor > 60) {
            throw new ValidationException("Floor must be between 0 and 60");
        }
        this.floor = floor;
    }

    public int getCapacity() {
        return capacity;
    }

    public void setCapacity(int capacity) throws ValidationException {
        if (capacity < 1 || capacity > 10) {
            throw new ValidationException("Capacity must be between 1 and 10 guests");
        }
        this.capacity = capacity;
    }

    public String getBedConfiguration() {
        return bedConfiguration;
    }

    public void setBedConfiguration(String bedConfiguration) {
        this.bedConfiguration = (bedConfiguration == null || bedConfiguration.isBlank())
                ? defaultBedConfiguration() : bedConfiguration.trim();
    }

    public Money getPricePerNight() {
        return pricePerNight;
    }

    public void setPricePerNight(Money pricePerNight) throws ValidationException {
        if (pricePerNight == null || pricePerNight.isNegative()) {
            throw new ValidationException("Price per night must be zero or more");
        }
        this.pricePerNight = pricePerNight;
    }

    /** Nightly rate for a stay. Subclasses may override for category-specific pricing. */
    public Money nightlyRate() {
        return pricePerNight;
    }

    public RoomStatus getStatus() {
        return status;
    }

    /** Moves the room to a new status if the transition table allows it. */
    public void changeStatus(RoomStatus next) throws InvalidRoomStatusTransitionException {
        if (next == null) {
            throw new InvalidRoomStatusTransitionException("A target room status is required");
        }
        if (!status.canTransitionTo(next)) {
            throw new InvalidRoomStatusTransitionException(
                    "Room " + roomNumber + " cannot move from " + status + " to " + next);
        }
        this.status = next;
    }

    /** Loads a status read from the database without applying transition rules. */
    public void restoreStatus(RoomStatus status) {
        this.status = status;
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    /** Amenity names such as "Wi-Fi" and "Mini bar". Read-only for callers; use setAmenities. */
    public java.util.List<String> getAmenities() {
        return java.util.Collections.unmodifiableList(amenities);
    }

    public void setAmenities(java.util.List<String> names) {
        this.amenities = new java.util.ArrayList<>(names);
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    @Override
    public String toString() {
        return roomNumber + " " + getCategory().getDisplayName();
    }
}
```

## src/main/java/com/hotelmanagement/model/room/RoomCategory.java

```java
package com.hotelmanagement.model.room;

/** Room categories from Phase 1 FR-03. Codes match room_types.code in the database. */
public enum RoomCategory {
    STANDARD("Standard"),
    DELUXE("Deluxe"),
    SUPER_DELUXE("Super Deluxe"),
    EXECUTIVE("Executive"),
    SUITE("Suite"),
    PRESIDENTIAL_SUITE("Presidential Suite");

    private final String displayName;

    RoomCategory(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }

    public static RoomCategory fromCode(String code) {
        return valueOf(code);
    }
}
```

## src/main/java/com/hotelmanagement/model/room/RoomFactory.java

```java
package com.hotelmanagement.model.room;

import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.value.Money;

/** Builds the correct Room subclass for a category code read from the database. */
public final class RoomFactory {

    private RoomFactory() {
    }

    public static Room create(RoomCategory category, String roomNumber, int floor, Money price)
            throws ValidationException {
        return switch (category) {
            case STANDARD -> new StandardRoom(roomNumber, floor, price);
            case DELUXE -> new DeluxeRoom(roomNumber, floor, price);
            case SUPER_DELUXE -> new SuperDeluxeRoom(roomNumber, floor, price);
            case EXECUTIVE -> new ExecutiveRoom(roomNumber, floor, price);
            case SUITE -> new SuiteRoom(roomNumber, floor, price);
            case PRESIDENTIAL_SUITE -> new PresidentialSuite(roomNumber, floor, price);
        };
    }
}
```

## src/main/java/com/hotelmanagement/model/room/RoomStatus.java

```java
package com.hotelmanagement.model.room;

import java.util.EnumSet;
import java.util.Set;

/**
 * Room lifecycle with validated transitions (Phase 1, section 8.3).
 * The transition table lives here, in one place, so every caller uses the same rules.
 */
public enum RoomStatus {
    AVAILABLE,
    RESERVED,
    OCCUPIED,
    CLEANING,
    MAINTENANCE;

    private Set<RoomStatus> allowedNext;

    static {
        AVAILABLE.allowedNext = EnumSet.of(RESERVED, OCCUPIED, MAINTENANCE);
        RESERVED.allowedNext = EnumSet.of(OCCUPIED, AVAILABLE, MAINTENANCE);
        OCCUPIED.allowedNext = EnumSet.of(CLEANING, MAINTENANCE);
        CLEANING.allowedNext = EnumSet.of(AVAILABLE, MAINTENANCE);
        MAINTENANCE.allowedNext = EnumSet.of(AVAILABLE, CLEANING);
    }

    /** Staying in the same status is always allowed (a no-op). */
    public boolean canTransitionTo(RoomStatus next) {
        return next == this || allowedNext.contains(next);
    }

    public Set<RoomStatus> allowedTransitions() {
        return EnumSet.copyOf(allowedNext);
    }
}
```

## src/main/java/com/hotelmanagement/model/room/StandardRoom.java

```java
package com.hotelmanagement.model.room;

import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.value.Money;

public final class StandardRoom extends Room {

    public StandardRoom(String roomNumber, int floor, Money price) throws ValidationException {
        super(roomNumber, floor, price);
    }

    @Override
    public RoomCategory getCategory() {
        return RoomCategory.STANDARD;
    }

    @Override
    protected String defaultBedConfiguration() {
        return "Queen";
    }
}
```

## src/main/java/com/hotelmanagement/model/room/SuiteRoom.java

```java
package com.hotelmanagement.model.room;

import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.value.Money;

public final class SuiteRoom extends Room {

    public SuiteRoom(String roomNumber, int floor, Money price) throws ValidationException {
        super(roomNumber, floor, price);
    }

    @Override
    public RoomCategory getCategory() {
        return RoomCategory.SUITE;
    }

    @Override
    protected String defaultBedConfiguration() {
        return "King + sofa bed";
    }
}
```

## src/main/java/com/hotelmanagement/model/room/SuperDeluxeRoom.java

```java
package com.hotelmanagement.model.room;

import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.value.Money;

public final class SuperDeluxeRoom extends Room {

    public SuperDeluxeRoom(String roomNumber, int floor, Money price) throws ValidationException {
        super(roomNumber, floor, price);
    }

    @Override
    public RoomCategory getCategory() {
        return RoomCategory.SUPER_DELUXE;
    }

    @Override
    protected String defaultBedConfiguration() {
        return "King";
    }
}
```

## src/main/java/com/hotelmanagement/model/user/Accountant.java

```java
package com.hotelmanagement.model.user;

import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.Role;

/** Finance: invoices, payments, refunds and financial reports. */
public final class Accountant extends User {

    public Accountant(String username, String fullName) throws ValidationException {
        super(Role.ACCOUNTANT, username, fullName);
    }

    @Override
    public String dashboardTitle() {
        return "Finance overview";
    }

    @Override
    public String describeDuties() {
        return "Records payments and refunds, tracks income and expenses, issues financial reports.";
    }
}
```

## src/main/java/com/hotelmanagement/model/user/Administrator.java

```java
package com.hotelmanagement.model.user;

import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.Role;

/** Full system access. Manages users, roles and hotel settings. */
public final class Administrator extends User {

    public Administrator(String username, String fullName) throws ValidationException {
        super(Role.ADMIN, username, fullName);
    }

    @Override
    public String dashboardTitle() {
        return "Administration overview";
    }

    @Override
    public String describeDuties() {
        return "Manages users, roles, hotel settings and has access to all modules.";
    }
}
```

## src/main/java/com/hotelmanagement/model/user/Customer.java

```java
package com.hotelmanagement.model.user;

import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.Role;

/** A guest who registered on the website. Can search and book rooms online; no staff permissions. */
public final class Customer extends User {

    public Customer(String username, String fullName) throws ValidationException {
        super(Role.CUSTOMER, username, fullName);
    }

    @Override
    public String dashboardTitle() {
        return "My bookings";
    }

    @Override
    public String describeDuties() {
        return "Searches rooms, books stays and pays for them online.";
    }
}
```

## src/main/java/com/hotelmanagement/model/user/HousekeepingStaff.java

```java
package com.hotelmanagement.model.user;

import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.Role;

/** Housekeeping: assigned rooms, cleaning status, maintenance reports. */
public final class HousekeepingStaff extends User {

    public HousekeepingStaff(String username, String fullName) throws ValidationException {
        super(Role.HOUSEKEEPING, username, fullName);
    }

    @Override
    public String dashboardTitle() {
        return "My rooms";
    }

    @Override
    public String describeDuties() {
        return "Cleans assigned rooms, updates their status and reports maintenance problems.";
    }
}
```

## src/main/java/com/hotelmanagement/model/user/Manager.java

```java
package com.hotelmanagement.model.user;

import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.Role;

/** Operational oversight: occupancy, staff, revenue and reports. Finance is read-only. */
public final class Manager extends User {

    public Manager(String username, String fullName) throws ValidationException {
        super(Role.MANAGER, username, fullName);
    }

    @Override
    public String dashboardTitle() {
        return "Operations dashboard";
    }

    @Override
    public String describeDuties() {
        return "Monitors occupancy and revenue, manages staff, reviews reports.";
    }
}
```

## src/main/java/com/hotelmanagement/model/user/Receptionist.java

```java
package com.hotelmanagement.model.user;

import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.Role;

/** Front desk: guests, reservations, check-in, check-out, billing. */
public final class Receptionist extends User {

    public Receptionist(String username, String fullName) throws ValidationException {
        super(Role.RECEPTIONIST, username, fullName);
    }

    @Override
    public String dashboardTitle() {
        return "Front desk";
    }

    @Override
    public String describeDuties() {
        return "Registers guests, books rooms, checks guests in and out, takes payments.";
    }
}
```

## src/main/java/com/hotelmanagement/model/user/RestaurantStaff.java

```java
package com.hotelmanagement.model.user;

import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.Role;

/** Restaurant: menu, orders, and charges posted to guest bills. */
public final class RestaurantStaff extends User {

    public RestaurantStaff(String username, String fullName) throws ValidationException {
        super(Role.RESTAURANT, username, fullName);
    }

    @Override
    public String dashboardTitle() {
        return "Restaurant orders";
    }

    @Override
    public String describeDuties() {
        return "Manages the menu and orders, and posts room-service charges to guest bills.";
    }
}
```

## src/main/java/com/hotelmanagement/model/user/User.java

```java
package com.hotelmanagement.model.user;

import com.hotelmanagement.model.BaseEntity;
import com.hotelmanagement.model.Permission;
import com.hotelmanagement.model.Role;
import com.hotelmanagement.model.contract.Authenticatable;
import com.hotelmanagement.exception.ValidationException;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/**
 * Abstract staff user. Each role has its own subclass (inheritance, Phase 1 section 10).
 *
 * Shared behaviour (login state, lockout, permissions) lives here.
 * Role-specific behaviour (dashboard title, duties) is overridden in subclasses,
 * so callers use the User reference and the correct version runs (polymorphism).
 */
public abstract class User extends BaseEntity implements Authenticatable {

    private final Role role;
    private String username;
    private String passwordHash;
    private String fullName;
    private String email;
    private boolean active = true;
    private int failedAttempts;
    private LocalDateTime lockedUntil;
    private LocalDateTime lastLoginAt;
    private Set<Permission> permissions = EnumSet.noneOf(Permission.class);

    protected User(Role role, String username, String fullName) throws ValidationException {
        this.role = role;
        setUsername(username);
        setFullName(fullName);
    }

    // ---- Encapsulated state -------------------------------------------------

    public Role getRole() {
        return role;
    }

    @Override
    public String getUsername() {
        return username;
    }

    public void setUsername(String username) throws ValidationException {
        if (username == null || !username.matches("[A-Za-z0-9._-]{3,50}")) {
            throw new ValidationException("Username must be 3 to 50 letters, digits, dot, dash or underscore");
        }
        this.username = username;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    /** Stores a BCrypt hash. Plain text is never accepted here. */
    public void setPasswordHash(String passwordHash) {
        if (passwordHash == null || !passwordHash.startsWith("$2")) {
            throw new IllegalArgumentException("Password must be stored as a BCrypt hash");
        }
        this.passwordHash = passwordHash;
    }

    /**
     * Used only when loading a row. Accepts the placeholder that the sample data uses until the
     * demo seeder runs, so loading a user never fails. Login still rejects placeholders.
     */
    public void restorePasswordHash(String storedHash) {
        this.passwordHash = storedHash;
    }

    public String getFullName() {
        return fullName;
    }

    public void setFullName(String fullName) throws ValidationException {
        if (fullName == null || fullName.isBlank() || fullName.length() > 120) {
            throw new ValidationException("Full name is required (max 120 characters)");
        }
        this.fullName = fullName.trim();
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = (email == null || email.isBlank()) ? null : email.trim();
    }

    @Override
    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public int getFailedAttempts() {
        return failedAttempts;
    }

    public void setFailedAttempts(int failedAttempts) {
        this.failedAttempts = failedAttempts;
    }

    public LocalDateTime getLockedUntil() {
        return lockedUntil;
    }

    public void setLockedUntil(LocalDateTime lockedUntil) {
        this.lockedUntil = lockedUntil;
    }

    public LocalDateTime getLastLoginAt() {
        return lastLoginAt;
    }

    public void setLastLoginAt(LocalDateTime lastLoginAt) {
        this.lastLoginAt = lastLoginAt;
    }

    public Set<Permission> getPermissions() {
        return Collections.unmodifiableSet(permissions);
    }

    public void setPermissions(Set<Permission> permissions) {
        this.permissions = EnumSet.copyOf(permissions.isEmpty()
                ? EnumSet.noneOf(Permission.class) : permissions);
    }

    public boolean hasPermission(Permission permission) {
        return permissions.contains(permission);
    }

    // ---- Shared domain behaviour -------------------------------------------

    @Override
    public boolean isLocked(LocalDateTime now) {
        return lockedUntil != null && lockedUntil.isAfter(now);
    }

    /** Records a failed login. Locks the account when the limit is reached. */
    public void recordFailedAttempt(int maxAttempts, int lockMinutes, LocalDateTime now) {
        failedAttempts++;
        if (failedAttempts >= maxAttempts) {
            lockedUntil = now.plusMinutes(lockMinutes);
            failedAttempts = 0;
        }
    }

    public void recordSuccessfulLogin(LocalDateTime now) {
        failedAttempts = 0;
        lockedUntil = null;
        lastLoginAt = now;
    }

    // ---- Polymorphic behaviour (overridden per role) -----------------------

    /** Title shown on the dashboard header for this role. */
    public abstract String dashboardTitle();

    /** One-line description of the job, shown on the profile screen. */
    public abstract String describeDuties();

    @Override
    public String toString() {
        return fullName + " (" + role.getDisplayName() + ")";
    }
}
```

## src/main/java/com/hotelmanagement/model/user/UserFactory.java

```java
package com.hotelmanagement.model.user;

import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.Role;

/**
 * Creates the right User subclass for a role code read from the database.
 * Keeps the switch on Role in one place.
 */
public final class UserFactory {

    private UserFactory() {
    }

    public static User create(Role role, String username, String fullName) throws ValidationException {
        return switch (role) {
            case ADMIN -> new Administrator(username, fullName);
            case MANAGER -> new Manager(username, fullName);
            case RECEPTIONIST -> new Receptionist(username, fullName);
            case ACCOUNTANT -> new Accountant(username, fullName);
            case HOUSEKEEPING -> new HousekeepingStaff(username, fullName);
            case RESTAURANT -> new RestaurantStaff(username, fullName);
            case CUSTOMER -> new Customer(username, fullName);
        };
    }
}
```

## src/main/java/com/hotelmanagement/model/value/DateRange.java

```java
package com.hotelmanagement.model.value;

import com.hotelmanagement.exception.ValidationException;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * Half-open date interval [start, end): a stay from 10 to 12 March covers the
 * nights of 10 and 11 March. Check-out day does not conflict with arrival day.
 */
public final class DateRange {

    private final LocalDate start;
    private final LocalDate end;

    public DateRange(LocalDate start, LocalDate end) throws ValidationException {
        if (start == null || end == null) {
            throw new ValidationException("Check-in and check-out dates are required");
        }
        if (!end.isAfter(start)) {
            throw new ValidationException("Check-out date must be after check-in date");
        }
        this.start = start;
        this.end = end;
    }

    public LocalDate getStart() {
        return start;
    }

    public LocalDate getEnd() {
        return end;
    }

    /** Number of nights, which is the number of room-nights this range holds. */
    public long nights() {
        return ChronoUnit.DAYS.between(start, end);
    }

    public boolean overlaps(DateRange other) {
        return start.isBefore(other.end) && end.isAfter(other.start);
    }

    public boolean contains(LocalDate date) {
        return !date.isBefore(start) && date.isBefore(end);
    }

    @Override
    public String toString() {
        return start + " to " + end;
    }
}
```

## src/main/java/com/hotelmanagement/model/value/Money.java

```java
package com.hotelmanagement.model.value;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Objects;

/**
 * Immutable monetary amount with exact decimal arithmetic (ADR-0005, NFR-03 money rule).
 * Always scale 2, rounded HALF_UP. Never use double for money.
 */
public final class Money implements Comparable<Money> {

    public static final Money ZERO = new Money(BigDecimal.ZERO);

    private final BigDecimal amount;

    private Money(BigDecimal amount) {
        this.amount = amount.setScale(2, RoundingMode.HALF_UP);
    }

    public static Money of(BigDecimal value) {
        Objects.requireNonNull(value, "amount");
        return new Money(value);
    }

    public static Money of(String value) {
        Objects.requireNonNull(value, "amount");
        return new Money(new BigDecimal(value.trim()));
    }

    public static Money of(long wholeUnits) {
        return new Money(BigDecimal.valueOf(wholeUnits));
    }

    public BigDecimal toBigDecimal() {
        return amount;
    }

    public Money add(Money other) {
        return new Money(amount.add(other.amount));
    }

    public Money subtract(Money other) {
        return new Money(amount.subtract(other.amount));
    }

    public Money multiply(long factor) {
        return new Money(amount.multiply(BigDecimal.valueOf(factor)));
    }

    /** Percentage of this amount, e.g. percent(10) for 10%. */
    public Money percent(BigDecimal percent) {
        return new Money(amount.multiply(percent).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP));
    }

    public boolean isZero() {
        return amount.signum() == 0;
    }

    public boolean isNegative() {
        return amount.signum() < 0;
    }

    public boolean isPositive() {
        return amount.signum() > 0;
    }

    @Override
    public int compareTo(Money other) {
        return amount.compareTo(other.amount);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof Money m && m.amount.compareTo(amount) == 0;
    }

    @Override
    public int hashCode() {
        return amount.hashCode();
    }

    /** Plain number with two decimals, for storage and CSV. */
    @Override
    public String toString() {
        return amount.toPlainString();
    }

    /** Human format with thousands separators, for screens and PDFs. */
    public String format() {
        return String.format("%,.2f", amount);
    }
}
```

## src/main/java/com/hotelmanagement/report/ReportExporter.java

```java
package com.hotelmanagement.report;

import com.hotelmanagement.exception.HotelException;
import com.hotelmanagement.exception.ValidationException;
import com.lowagie.text.Document;
import com.lowagie.text.Font;
import com.lowagie.text.FontFactory;
import com.lowagie.text.PageSize;
import com.lowagie.text.Paragraph;
import com.lowagie.text.Phrase;
import com.lowagie.text.pdf.PdfPCell;
import com.lowagie.text.pdf.PdfPTable;
import com.lowagie.text.pdf.PdfWriter;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/** Writes a ReportTable as CSV (UTF-8 with BOM, so Excel opens it correctly) or PDF (OpenPDF). */
public final class ReportExporter {

    public void toCsv(ReportTable table, Path file) throws HotelException {
        StringBuilder sb = new StringBuilder();
        sb.append('﻿');
        sb.append(table.title()).append(System.lineSeparator());
        sb.append(table.period()).append(System.lineSeparator());
        sb.append(String.join(",", table.headers())).append(System.lineSeparator());
        for (List<String> row : table.rows()) {
            sb.append(row.stream().map(ReportExporter::csvCell).reduce((a, b) -> a + "," + b).orElse(""))
                    .append(System.lineSeparator());
        }
        if (table.total() != null) {
            sb.append(csvCell(table.total())).append(System.lineSeparator());
        }
        try {
            Files.createDirectories(file.toAbsolutePath().getParent());
            Files.writeString(file, sb.toString(), StandardCharsets.UTF_8);
        } catch (IOException e) {
            throw new ValidationException("Could not write the CSV file: " + e.getMessage());
        }
    }

    public void toPdf(ReportTable table, Path file, String hotelName) throws HotelException {
        try {
            Files.createDirectories(file.toAbsolutePath().getParent());
            try (OutputStream out = Files.newOutputStream(file)) {
                Document doc = new Document(PageSize.A4.rotate(), 36, 36, 40, 40);
                PdfWriter.getInstance(doc, out);
                doc.open();
                Font title = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 16);
                Font small = FontFactory.getFont(FontFactory.HELVETICA, 10);
                doc.add(new Paragraph(hotelName == null ? "Hotel" : hotelName, small));
                doc.add(new Paragraph(table.title(), title));
                doc.add(new Paragraph(table.period(), small));
                doc.add(new Paragraph(" "));

                PdfPTable pdf = new PdfPTable(table.headers().size());
                pdf.setWidthPercentage(100);
                Font head = FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10);
                for (String h : table.headers()) {
                    PdfPCell cell = new PdfPCell(new Phrase(h, head));
                    cell.setBackgroundColor(new java.awt.Color(0x1F, 0x4E, 0x79));
                    cell.setPhrase(new Phrase(h, FontFactory.getFont(FontFactory.HELVETICA_BOLD, 10, java.awt.Color.WHITE)));
                    pdf.addCell(cell);
                }
                for (List<String> row : table.rows()) {
                    for (String value : row) {
                        pdf.addCell(new Phrase(value, small));
                    }
                }
                doc.add(pdf);
                doc.add(new Paragraph(" "));
                if (table.total() != null) {
                    doc.add(new Paragraph(table.total(), FontFactory.getFont(FontFactory.HELVETICA_BOLD, 11)));
                }
                doc.close();
            }
        } catch (IOException | com.lowagie.text.DocumentException e) {
            throw new ValidationException("Could not write the PDF file: " + e.getMessage());
        }
    }

    private static String csvCell(String value) {
        if (value == null) {
            return "";
        }
        boolean quote = value.contains(",") || value.contains("\"") || value.contains("\n");
        String escaped = value.replace("\"", "\"\"");
        return quote ? "\"" + escaped + "\"" : escaped;
    }
}
```

## src/main/java/com/hotelmanagement/report/ReportGenerator.java

```java
package com.hotelmanagement.report;

import com.hotelmanagement.exception.HotelException;
import com.hotelmanagement.repository.Database;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;

/**
 * Template method for reports (Phase 1, section 10.5; ADR-0006). The pipeline is fixed:
 * open a read connection, collect the data, format it into a table. Subclasses supply
 * only the collect and format steps, so every report follows the same flow.
 */
public abstract class ReportGenerator {

    /** Intermediate data passed from collect() to format(). Each report defines its own shape. */
    protected interface Data {
    }

    /** The public entry point. Final so the pipeline cannot be changed by a subclass. */
    public final ReportTable generate(LocalDate from, LocalDate to) throws HotelException {
        if (to.isBefore(from)) {
            throw new com.hotelmanagement.exception.ValidationException("The end date cannot be before the start date");
        }
        return Database.read(c -> format(collect(c, from, to), from, to));
    }

    /** Reads the figures for the period. Runs on a background thread. */
    protected abstract Data collect(Connection c, LocalDate from, LocalDate to) throws SQLException;

    /** Turns the figures into a printable table. */
    protected abstract ReportTable format(Data data, LocalDate from, LocalDate to);

    /** Human title used in the screen, CSV file name and PDF heading. */
    public abstract String title();
}
```

## src/main/java/com/hotelmanagement/report/ReportLibrary.java

```java
package com.hotelmanagement.report;

import com.hotelmanagement.model.value.Money;
import com.hotelmanagement.repository.ReportRepository;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The seven report types from Phase 1 FR-12. Each one extends ReportGenerator and differs only in
 * what it reads and how it lays the rows out.
 */
public final class ReportLibrary {

    private ReportLibrary() {
    }

    public static ReportGenerator revenue() {
        return new RevenueReport();
    }

    public static ReportGenerator occupancy() {
        return new OccupancyReport();
    }

    public static ReportGenerator payments() {
        return new PaymentReport();
    }

    public static ReportGenerator bookings() {
        return new BookingReport();
    }

    public static ReportGenerator outstanding() {
        return new OutstandingReport();
    }

    public static ReportGenerator attendance() {
        return new AttendanceReport();
    }

    public static ReportGenerator inventory() {
        return new InventoryReport();
    }

    /** Revenue per day, with a grand total. */
    private static final class RevenueReport extends ReportGenerator {
        private record Data(List<ReportRepository.Point> days, Money total) implements ReportGenerator.Data {
        }

        @Override
        protected ReportGenerator.Data collect(Connection c, LocalDate from, LocalDate to) throws SQLException {
            ReportRepository repo = new ReportRepository();
            return new Data(repo.revenueByDay(c, from, to), repo.paymentTotal(c, from, to));
        }

        @Override
        protected ReportTable format(ReportGenerator.Data d, LocalDate from, LocalDate to) {
            Data data = (Data) d;
            List<List<String>> rows = new ArrayList<>();
            for (ReportRepository.Point p : data.days()) {
                rows.add(List.of(p.label(), p.money().format(), String.valueOf(p.count())));
            }
            return new ReportTable(title(), from + " to " + to, List.of("Date", "Revenue", "Payments"), rows,
                    "Total revenue: " + data.total().format());
        }

        @Override
        public String title() {
            return "Revenue report";
        }
    }

    /** Occupancy percentage per day. */
    private static final class OccupancyReport extends ReportGenerator {
        private record Data(List<ReportRepository.Point> days) implements ReportGenerator.Data {
        }

        @Override
        protected ReportGenerator.Data collect(Connection c, LocalDate from, LocalDate to) throws SQLException {
            return new Data(new ReportRepository().occupancy(c, from, to));
        }

        @Override
        protected ReportTable format(ReportGenerator.Data d, LocalDate from, LocalDate to) {
            List<List<String>> rows = new ArrayList<>();
            long sum = 0;
            for (ReportRepository.Point p : ((Data) d).days()) {
                rows.add(List.of(p.label(), p.count() + "%"));
                sum += p.count();
            }
            long average = rows.isEmpty() ? 0 : sum / rows.size();
            return new ReportTable(title(), from + " to " + to, List.of("Date", "Occupancy"), rows,
                    "Average occupancy: " + average + "%");
        }

        @Override
        public String title() {
            return "Room occupancy";
        }
    }

    /** Payments grouped by method. */
    private static final class PaymentReport extends ReportGenerator {
        private record Data(List<ReportRepository.Point> byMethod, Money total) implements ReportGenerator.Data {
        }

        @Override
        protected ReportGenerator.Data collect(Connection c, LocalDate from, LocalDate to) throws SQLException {
            ReportRepository repo = new ReportRepository();
            return new Data(repo.paymentsByMethod(c, from, to), repo.paymentTotal(c, from, to));
        }

        @Override
        protected ReportTable format(ReportGenerator.Data d, LocalDate from, LocalDate to) {
            Data data = (Data) d;
            List<List<String>> rows = new ArrayList<>();
            for (ReportRepository.Point p : data.byMethod()) {
                rows.add(List.of(p.label(), String.valueOf(p.count()), p.money().format()));
            }
            return new ReportTable(title(), from + " to " + to, List.of("Method", "Count", "Amount"), rows,
                    "Total collected: " + data.total().format());
        }

        @Override
        public String title() {
            return "Payments by method";
        }
    }

    /** Reservations by arrival date. */
    private static final class BookingReport extends ReportGenerator {
        private record Data(List<String> lines) implements ReportGenerator.Data {
        }

        @Override
        protected ReportGenerator.Data collect(Connection c, LocalDate from, LocalDate to) throws SQLException {
            return new Data(new ReportRepository().bookingHistory(c, from, to));
        }

        @Override
        protected ReportTable format(ReportGenerator.Data d, LocalDate from, LocalDate to) {
            List<List<String>> rows = new ArrayList<>();
            for (String line : ((Data) d).lines()) {
                rows.add(List.of(line.split(",", -1)));
            }
            return new ReportTable(title(), from + " to " + to,
                    List.of("Confirmation", "Guest", "Check-in", "Check-out", "Status"), rows,
                    rows.size() + " reservation(s)");
        }

        @Override
        public String title() {
            return "Booking history";
        }
    }

    /** Invoices with an unpaid balance. Date range does not apply. */
    private static final class OutstandingReport extends ReportGenerator {
        private record Data(List<String> lines) implements ReportGenerator.Data {
        }

        @Override
        protected ReportGenerator.Data collect(Connection c, LocalDate from, LocalDate to) throws SQLException {
            return new Data(new ReportRepository().outstanding(c));
        }

        @Override
        protected ReportTable format(ReportGenerator.Data d, LocalDate from, LocalDate to) {
            List<List<String>> rows = new ArrayList<>();
            for (String line : ((Data) d).lines()) {
                rows.add(List.of(line.split(",", -1)));
            }
            return new ReportTable(title(), "As of " + LocalDate.now(),
                    List.of("Invoice", "Guest", "Total", "Paid", "Balance", "Status"), rows,
                    rows.size() + " open invoice(s)");
        }

        @Override
        public String title() {
            return "Outstanding payments";
        }
    }

    /** Attendance counts by status for the period. */
    private static final class AttendanceReport extends ReportGenerator {
        private record Data(Map<String, Long> counts) implements ReportGenerator.Data {
        }

        @Override
        protected ReportGenerator.Data collect(Connection c, LocalDate from, LocalDate to) throws SQLException {
            return new Data(new ReportRepository().attendanceSummary(c, from, to));
        }

        @Override
        protected ReportTable format(ReportGenerator.Data d, LocalDate from, LocalDate to) {
            List<List<String>> rows = new ArrayList<>();
            long total = 0;
            for (Map.Entry<String, Long> e : ((Data) d).counts().entrySet()) {
                rows.add(List.of(e.getKey(), String.valueOf(e.getValue())));
                total += e.getValue();
            }
            return new ReportTable(title(), from + " to " + to, List.of("Status", "Days"), rows,
                    "Attendance records: " + total);
        }

        @Override
        public String title() {
            return "Staff attendance";
        }
    }

    /** Inventory items at or below reorder level. */
    private static final class InventoryReport extends ReportGenerator {
        private record Data(List<String> lines) implements ReportGenerator.Data {
        }

        @Override
        protected ReportGenerator.Data collect(Connection c, LocalDate from, LocalDate to) throws SQLException {
            return new Data(new ReportRepository().lowStock(c));
        }

        @Override
        protected ReportTable format(ReportGenerator.Data d, LocalDate from, LocalDate to) {
            List<List<String>> rows = new ArrayList<>();
            for (String line : ((Data) d).lines()) {
                rows.add(List.of(line.split(",", -1)));
            }
            return new ReportTable(title(), "As of " + LocalDate.now(),
                    List.of("SKU", "Item", "On hand", "Reorder level"), rows,
                    rows.size() + " item(s) at or below reorder level");
        }

        @Override
        public String title() {
            return "Low stock";
        }
    }
}
```

## src/main/java/com/hotelmanagement/report/ReportTable.java

```java
package com.hotelmanagement.report;

import java.util.List;

/** A report ready to show or export: a title, column headings, rows, and an optional total line. */
public record ReportTable(String title, String period, List<String> headers, List<List<String>> rows, String total) {

    public ReportTable {
        headers = List.copyOf(headers);
        rows = rows.stream().map(List::copyOf).toList();
    }
}
```

## src/main/java/com/hotelmanagement/repository/BillingRepository.java

```java
package com.hotelmanagement.repository;

import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.billing.Invoice;
import com.hotelmanagement.model.billing.InvoiceItem;
import com.hotelmanagement.model.billing.InvoiceStatus;
import com.hotelmanagement.model.billing.Payment;
import com.hotelmanagement.model.billing.PaymentMethod;
import com.hotelmanagement.model.billing.Refund;
import com.hotelmanagement.model.value.Money;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Invoices, invoice items, payments and refunds. Totals are stored (ADR-0005). */
public final class BillingRepository {

    /** Row for the invoices screen. */
    public record InvoiceSummary(long id, String number, String guestName, InvoiceStatus status,
                                 Money total, Money paid, Money balance, LocalDateTime issuedAt) {
    }

    /** Row for the payment history. */
    public record PaymentRow(long id, PaymentMethod method, Money amount, String reference,
                             LocalDateTime paidAt, String status) {
    }

    /** Inserts an invoice and assigns its number from its id. Returns the new id. */
    public long insertInvoice(Connection c, Invoice inv, long createdBy) throws SQLException {
        String sql = """
                INSERT INTO invoices (invoice_number, reservation_id, guest_id, status, tax_rate, created_by)
                VALUES (?, ?, ?, ?, ?, ?)
                """;
        try (PreparedStatement ps = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, "TMP-" + System.nanoTime());
            ps.setObject(2, inv.getReservationId());
            ps.setObject(3, inv.getGuestId());
            ps.setString(4, inv.getStatus().name());
            ps.setBigDecimal(5, inv.getTaxRate());
            ps.setLong(6, createdBy);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                keys.next();
                inv.setId(keys.getLong(1));
            }
        }
        try (PreparedStatement ps = c.prepareStatement(
                "UPDATE invoices SET invoice_number = CONCAT('INV-', DATE_FORMAT(CURDATE(), '%Y%m%d'), '-', LPAD(id, 6, '0')) WHERE id = ?")) {
            ps.setLong(1, inv.getId());
            ps.executeUpdate();
        }
        return inv.getId();
    }

    /** Writes the stored totals: subtotal, tax, discount, total, paid, balance and status. */
    public void saveTotals(Connection c, Invoice inv) throws SQLException {
        String sql = """
                UPDATE invoices SET subtotal = ?, tax_rate = ?, tax_amount = ?, discount_amount = ?,
                       total_amount = ?, paid_amount = ?, balance_due = ?, status = ?
                 WHERE id = ?
                """;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setBigDecimal(1, inv.subtotal().toBigDecimal());
            ps.setBigDecimal(2, inv.getTaxRate());
            ps.setBigDecimal(3, inv.taxAmount().toBigDecimal());
            ps.setBigDecimal(4, inv.getDiscount().toBigDecimal());
            ps.setBigDecimal(5, inv.total().toBigDecimal());
            ps.setBigDecimal(6, inv.paidAmount().toBigDecimal());
            ps.setBigDecimal(7, inv.balanceDue().toBigDecimal());
            ps.setString(8, inv.getStatus().name());
            ps.setLong(9, inv.getId());
            ps.executeUpdate();
        }
    }

    public void insertItem(Connection c, long invoiceId, InvoiceItem item) throws SQLException {
        String sql = """
                INSERT INTO invoice_items (invoice_id, item_type, description, room_id, restaurant_order_id,
                                           quantity, unit_price, line_total)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setLong(1, invoiceId);
            ps.setString(2, item.getType().name());
            ps.setString(3, item.getDescription());
            ps.setObject(4, item.getRoomId());
            ps.setObject(5, item.getRestaurantOrderId());
            ps.setInt(6, item.getQuantity());
            ps.setBigDecimal(7, item.getUnitPrice().toBigDecimal());
            ps.setBigDecimal(8, item.lineTotal().toBigDecimal());
            ps.executeUpdate();
        }
    }

    public long insertPayment(Connection c, Payment p, long receivedBy) throws SQLException {
        String sql = """
                INSERT INTO payments (invoice_id, amount, method, reference, status, paid_at, received_by)
                VALUES (?, ?, ?, ?, 'COMPLETED', ?, ?)
                """;
        try (PreparedStatement ps = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, p.getInvoiceId());
            ps.setBigDecimal(2, p.getAmount().toBigDecimal());
            ps.setString(3, p.getMethod().name());
            ps.setString(4, p.getReference());
            ps.setTimestamp(5, java.sql.Timestamp.valueOf(p.getPaidAt()));
            ps.setLong(6, receivedBy);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                keys.next();
                return keys.getLong(1);
            }
        }
    }

    public long insertRefund(Connection c, long paymentId, long invoiceId, Refund refund, long processedBy)
            throws SQLException {
        String sql = """
                INSERT INTO refunds (payment_id, invoice_id, amount, reason, processed_by)
                VALUES (?, ?, ?, ?, ?)
                """;
        try (PreparedStatement ps = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, paymentId);
            ps.setLong(2, invoiceId);
            ps.setBigDecimal(3, refund.getAmount().toBigDecimal());
            ps.setString(4, refund.getReason());
            ps.setLong(5, processedBy);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                keys.next();
                return keys.getLong(1);
            }
        }
    }

    /** Rebuilds an invoice with its items, from the database. */
    public Optional<Invoice> findById(Connection c, long id) throws SQLException, ValidationException {
        String sql = """
                SELECT id, invoice_number, reservation_id, guest_id, status, tax_rate, discount_amount, paid_amount
                  FROM invoices WHERE id = ?
                """;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return Optional.empty();
                }
                Long reservationId = Database.longOrNull(rs, "reservation_id");
                Long guestId = Database.longOrNull(rs, "guest_id");
                Invoice inv = new Invoice(rs.getString("invoice_number"), reservationId, guestId,
                        rs.getBigDecimal("tax_rate"));
                inv.setId(rs.getLong("id"));
                inv.setDiscount(Money.of(rs.getBigDecimal("discount_amount")));
                inv.setPaidAmount(Money.of(rs.getBigDecimal("paid_amount")));
                loadItems(c, inv, id);
                inv.setStatus(InvoiceStatus.valueOf(rs.getString("status")));
                return Optional.of(inv);
            }
        }
    }

    public Optional<Long> findInvoiceIdForReservation(Connection c, long reservationId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT id FROM invoices WHERE reservation_id = ? AND status <> 'VOID' ORDER BY id DESC LIMIT 1")) {
            ps.setLong(1, reservationId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(rs.getLong(1)) : Optional.empty();
            }
        }
    }

    /** Open invoice for a guest's room, used when posting restaurant charges. */
    public Optional<Long> findOpenInvoiceForRoomStay(Connection c, long reservationId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT id FROM invoices WHERE reservation_id = ? AND status IN ('OPEN','PARTIALLY_PAID') ORDER BY id DESC LIMIT 1")) {
            ps.setLong(1, reservationId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(rs.getLong(1)) : Optional.empty();
            }
        }
    }

    public List<InvoiceSummary> list(Connection c, InvoiceStatus status, String text) throws SQLException {
        String sql = """
                SELECT i.id, i.invoice_number, g.full_name, i.status, i.total_amount, i.paid_amount,
                       i.balance_due, i.issued_at
                  FROM invoices i LEFT JOIN guests g ON g.id = i.guest_id
                 WHERE (? IS NULL OR i.status = ?)
                   AND (? IS NULL OR i.invoice_number LIKE ? OR g.full_name LIKE ?)
                 ORDER BY i.issued_at DESC, i.id DESC
                 LIMIT 500
                """;
        String like = text == null || text.isBlank() ? null : "%" + text.trim() + "%";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            String s = status == null ? null : status.name();
            ps.setString(1, s);
            ps.setString(2, s);
            ps.setString(3, like);
            ps.setString(4, like);
            ps.setString(5, like);
            List<InvoiceSummary> out = new ArrayList<>();
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(new InvoiceSummary(rs.getLong("id"), rs.getString("invoice_number"),
                            rs.getString("full_name") == null ? "Walk-in" : rs.getString("full_name"),
                            InvoiceStatus.valueOf(rs.getString("status")),
                            Money.of(rs.getBigDecimal("total_amount")), Money.of(rs.getBigDecimal("paid_amount")),
                            Money.of(rs.getBigDecimal("balance_due")),
                            rs.getTimestamp("issued_at").toLocalDateTime()));
                }
            }
            return out;
        }
    }

    public List<PaymentRow> paymentsFor(Connection c, long invoiceId) throws SQLException {
        List<PaymentRow> rows = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT id, method, amount, reference, paid_at, status FROM payments WHERE invoice_id = ? ORDER BY paid_at, id")) {
            ps.setLong(1, invoiceId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    rows.add(new PaymentRow(rs.getLong("id"), PaymentMethod.valueOf(rs.getString("method")),
                            Money.of(rs.getBigDecimal("amount")), rs.getString("reference"),
                            rs.getTimestamp("paid_at").toLocalDateTime(), rs.getString("status")));
                }
            }
        }
        return rows;
    }

    /** Completed payments that have not been refunded in full, for the refund screen. */
    public List<PaymentRow> refundablePayments(Connection c, long invoiceId) throws SQLException {
        List<PaymentRow> rows = new ArrayList<>();
        String sql = """
                SELECT p.id, p.method, p.amount - COALESCE(SUM(rf.amount), 0) AS remaining,
                       p.reference, p.paid_at, p.status
                  FROM payments p LEFT JOIN refunds rf ON rf.payment_id = p.id
                 WHERE p.invoice_id = ? AND p.status = 'COMPLETED'
                 GROUP BY p.id, p.method, p.amount, p.reference, p.paid_at, p.status
                HAVING remaining > 0
                 ORDER BY p.paid_at
                """;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setLong(1, invoiceId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    rows.add(new PaymentRow(rs.getLong("id"), PaymentMethod.valueOf(rs.getString("method")),
                            Money.of(rs.getBigDecimal("remaining")), rs.getString("reference"),
                            rs.getTimestamp("paid_at").toLocalDateTime(), rs.getString("status")));
                }
            }
        }
        return rows;
    }

    private void loadItems(Connection c, Invoice inv, long invoiceId) throws SQLException, ValidationException {
        String sql = """
                SELECT item_type, description, quantity, unit_price, room_id, restaurant_order_id
                  FROM invoice_items WHERE invoice_id = ? ORDER BY id
                """;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setLong(1, invoiceId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    inv.addItem(new InvoiceItem(InvoiceItem.Type.valueOf(rs.getString("item_type")),
                            rs.getString("description"), rs.getInt("quantity"),
                            Money.of(rs.getBigDecimal("unit_price")),
                            Database.longOrNull(rs, "room_id"), Database.longOrNull(rs, "restaurant_order_id")));
                }
            }
        }
    }

    /** Sum of completed payments in a date range (used by the revenue report). */
    static BigDecimal zeroIfNull(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }
}
```

## src/main/java/com/hotelmanagement/repository/ConnectionManager.java

```java
package com.hotelmanagement.repository;

import com.hotelmanagement.config.DatabaseConfig;
import com.hotelmanagement.exception.DatabaseOperationException;
import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Owns the HikariCP connection pool. The only singleton in the data layer
 * (see class-diagram notes in docs/uml/02-class-diagram.md).
 *
 * Usage: try (Connection c = ConnectionManager.getInstance().getConnection()) { ... }
 * Callers must close the connection; closing returns it to the pool.
 */
public final class ConnectionManager implements AutoCloseable {

    private static final Logger LOG = Logger.getLogger(ConnectionManager.class.getName());
    private static volatile ConnectionManager instance;

    private final HikariDataSource dataSource;

    private ConnectionManager(DatabaseConfig config) {
        HikariConfig hc = new HikariConfig();
        hc.setJdbcUrl(config.getUrl());
        hc.setUsername(config.getUser());
        hc.setPassword(config.getPassword());
        hc.setPoolName("hms-pool");
        hc.setMaximumPoolSize(8);          // desktop app: a handful of concurrent background tasks
        hc.setMinimumIdle(2);
        hc.setConnectionTimeout(5_000);    // fail fast if MySQL is down
        hc.setIdleTimeout(300_000);
        hc.setAutoCommit(true);            // services opt into transactions explicitly
        hc.addDataSourceProperty("cachePrepStmts", "true");
        hc.addDataSourceProperty("prepStmtCacheSize", "250");
        hc.addDataSourceProperty("useServerPrepStmts", "true");
        this.dataSource = new HikariDataSource(hc);
    }

    /** Initialises the pool from the default configuration on first use. */
    public static ConnectionManager getInstance() throws DatabaseOperationException {
        if (instance == null) {
            synchronized (ConnectionManager.class) {
                if (instance == null) {
                    instance = new ConnectionManager(DatabaseConfig.load());
                }
            }
        }
        return instance;
    }

    /** Initialises the pool with explicit settings (used by tests). */
    public static synchronized ConnectionManager initialise(DatabaseConfig config) {
        if (instance != null) {
            instance.close();
        }
        instance = new ConnectionManager(config);
        return instance;
    }

    public Connection getConnection() throws DatabaseOperationException {
        try {
            return dataSource.getConnection();
        } catch (SQLException e) {
            LOG.log(Level.SEVERE, "Cannot obtain connection from pool", e);
            throw new DatabaseOperationException(
                    "Cannot connect to the database. Check that MySQL is running and db.properties is correct.", e);
        }
    }

    /** Lightweight health check used at start-up and by the dashboard status light. */
    public boolean isHealthy() {
        try (Connection c = getConnection()) {
            return c.isValid(2);
        } catch (DatabaseOperationException e) {
            return false;
        } catch (SQLException e) {
            return false;
        }
    }

    /** Closes the pool if it was started. Safe to call when the app never connected. */
    public static synchronized void shutdown() {
        if (instance != null) {
            instance.close();
            instance = null;
        }
    }

    @Override
    public void close() {
        dataSource.close();
    }
}
```

## src/main/java/com/hotelmanagement/repository/Database.java

```java
package com.hotelmanagement.repository;

import com.hotelmanagement.exception.DatabaseOperationException;
import com.hotelmanagement.exception.HotelException;

import java.sql.Connection;
import java.sql.SQLException;

/**
 * Runs database work with correct connection handling.
 *
 *  - read(...)     : one pooled connection, auto-commit, closed afterwards.
 *  - transact(...) : one connection, one transaction. Commit on success, rollback on
 *                    any exception. Domain exceptions (HotelException) pass through unchanged;
 *                    SQL errors become DatabaseOperationException.
 *
 * Services decide transaction boundaries by choosing transact(); repositories
 * never open or commit transactions themselves (ADR-0002, NFR-04).
 */
public final class Database {

    private Database() {
    }

    @FunctionalInterface
    public interface Work<T> {
        T run(Connection connection) throws Exception;
    }

    public static <T> T read(Work<T> work) throws HotelException {
        try (Connection c = ConnectionManager.getInstance().getConnection()) {
            return work.run(c);
        } catch (HotelException e) {
            throw e;
        } catch (SQLException e) {
            throw new DatabaseOperationException(friendly(e), e);
        } catch (Exception e) {
            throw new DatabaseOperationException("Unexpected error: " + e.getMessage(), e);
        }
    }

    public static <T> T transact(Work<T> work) throws HotelException {
        try (Connection c = ConnectionManager.getInstance().getConnection()) {
            boolean previousAutoCommit = c.getAutoCommit();
            c.setAutoCommit(false);
            try {
                T result = work.run(c);
                c.commit();
                return result;
            } catch (HotelException e) {
                rollbackQuietly(c);
                throw e;
            } catch (SQLException e) {
                rollbackQuietly(c);
                throw new DatabaseOperationException(friendly(e), e);
            } catch (Exception e) {
                rollbackQuietly(c);
                throw new DatabaseOperationException("Unexpected error: " + e.getMessage(), e);
            } finally {
                c.setAutoCommit(previousAutoCommit);
            }
        } catch (SQLException e) {
            throw new DatabaseOperationException(friendly(e), e);
        }
    }

    /**
     * Reads a BIGINT UNSIGNED column that may be NULL. Connector/J returns BigInteger for
     * unsigned columns through getObject, so this reads a long and checks for NULL instead.
     */
    public static Long longOrNull(java.sql.ResultSet rs, String column) throws SQLException {
        long value = rs.getLong(column);
        return rs.wasNull() ? null : value;
    }

    public static Long longOrNull(java.sql.ResultSet rs, int index) throws SQLException {
        long value = rs.getLong(index);
        return rs.wasNull() ? null : value;
    }

    private static void rollbackQuietly(Connection c) {
        try {
            c.rollback();
        } catch (SQLException ignored) {
            // The original failure is the one the caller needs to see.
        }
    }

    /** Converts common MySQL errors into text a user can act on. */
    static String friendly(SQLException e) {
        return switch (e.getErrorCode()) {
            case 1062 -> "This record already exists (duplicate value).";
            case 1452 -> "A linked record does not exist, so the change was refused.";
            case 1451 -> "This record is used elsewhere and cannot be deleted.";
            case 3819, 4025 -> "A value breaks a database rule: " + e.getMessage();
            default -> "Database error. Details were written to the log.";
        };
    }
}
```

## src/main/java/com/hotelmanagement/repository/GuestRepository.java

```java
package com.hotelmanagement.repository;

import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.operations.Guest;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Guest profiles. Search runs in SQL with LIKE and bound parameters (NFR-06). */
public final class GuestRepository {

    private static final String SELECT = """
            SELECT id, full_name, phone, email, address, nationality, id_type, id_number, created_at
              FROM guests
            """;

    public List<Guest> search(Connection c, String text) throws SQLException, ValidationException {
        String like = "%" + (text == null ? "" : text.trim()) + "%";
        String sql = SELECT + """
                 WHERE full_name LIKE ? OR phone LIKE ? OR email LIKE ? OR id_number LIKE ?
                 ORDER BY full_name
                 LIMIT 200
                """;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            for (int i = 1; i <= 4; i++) {
                ps.setString(i, like);
            }
            return read(ps.executeQuery());
        }
    }

    public Optional<Guest> findById(Connection c, long id) throws SQLException, ValidationException {
        try (PreparedStatement ps = c.prepareStatement(SELECT + " WHERE id = ?")) {
            ps.setLong(1, id);
            List<Guest> list = read(ps.executeQuery());
            return list.stream().findFirst();
        }
    }

    public long insert(Connection c, Guest g) throws SQLException {
        String sql = """
                INSERT INTO guests (full_name, phone, email, address, nationality, id_type, id_number)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """;
        try (PreparedStatement ps = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            bind(ps, g);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                keys.next();
                g.setId(keys.getLong(1));
            }
            return g.getId();
        }
    }

    public void update(Connection c, Guest g) throws SQLException {
        String sql = """
                UPDATE guests SET full_name = ?, phone = ?, email = ?, address = ?, nationality = ?,
                       id_type = ?, id_number = ?
                 WHERE id = ?
                """;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            bind(ps, g);
            ps.setLong(8, g.getId());
            ps.executeUpdate();
        }
    }

    /** True when the guest has an invoice that is not fully paid or voided. */
    public boolean hasOpenBalance(Connection c, long guestId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT COUNT(*) FROM invoices WHERE guest_id = ? AND status IN ('OPEN','PARTIALLY_PAID')")) {
            ps.setLong(1, guestId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1) > 0;
            }
        }
    }

    /** Sum of unpaid balances on open invoices for this guest. */
    public com.hotelmanagement.model.value.Money outstandingBalance(Connection c, long guestId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT COALESCE(SUM(balance_due), 0) FROM invoices WHERE guest_id = ? AND status IN ('OPEN','PARTIALLY_PAID')")) {
            ps.setLong(1, guestId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return com.hotelmanagement.model.value.Money.of(rs.getBigDecimal(1));
            }
        }
    }

    private void bind(PreparedStatement ps, Guest g) throws SQLException {
        ps.setString(1, g.getFullName());
        ps.setString(2, g.getPhone());
        ps.setString(3, g.getEmail());
        ps.setString(4, g.getAddress());
        ps.setString(5, g.getNationality());
        ps.setString(6, g.getIdType() == null ? null : g.getIdType().name());
        ps.setString(7, g.getIdNumber());
    }

    private List<Guest> read(ResultSet rs) throws SQLException, ValidationException {
        List<Guest> guests = new ArrayList<>();
        try (rs) {
            while (rs.next()) {
                Guest g = new Guest(rs.getString("full_name"), rs.getString("phone"));
                g.setId(rs.getLong("id"));
                g.setEmail(rs.getString("email"));
                g.setAddress(rs.getString("address"));
                g.setNationality(rs.getString("nationality"));
                String type = rs.getString("id_type");
                g.restoreIdentity(type == null ? null : Guest.IdType.valueOf(type), rs.getString("id_number"));
                g.setCreatedAt(rs.getTimestamp("created_at").toLocalDateTime());
                guests.add(g);
            }
        }
        return guests;
    }
}
```

## src/main/java/com/hotelmanagement/repository/HousekeepingRepository.java

```java
package com.hotelmanagement.repository;

import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.operations.HousekeepingTask;
import com.hotelmanagement.model.operations.MaintenanceRequest;

import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Housekeeping tasks and maintenance requests. */
public final class HousekeepingRepository {

    /** Row for the task table. */
    public record TaskRow(long id, String roomNumber, String taskType, String status,
                          String assignedTo, java.time.LocalDate scheduledDate, String notes) {
    }

    /** Row for the maintenance table. */
    public record MaintenanceRow(long id, String roomNumber, String priority, String status,
                                 String description, LocalDateTime createdAt) {
    }

    public List<TaskRow> listTasks(Connection c, String statusFilter, Long employeeId) throws SQLException {
        String sql = """
                SELECT t.id, rm.room_number, t.task_type, t.status, e.full_name AS assignee,
                       t.scheduled_date, t.notes
                  FROM housekeeping_tasks t
                  JOIN rooms rm ON rm.id = t.room_id
                  LEFT JOIN employees e ON e.id = t.assigned_employee_id
                 WHERE (? IS NULL OR t.status = ?)
                   AND (? IS NULL OR t.assigned_employee_id = ?)
                 ORDER BY FIELD(t.status, 'IN_PROGRESS','PENDING','DONE','CANCELLED'), t.scheduled_date, rm.room_number
                """;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, statusFilter);
            ps.setString(2, statusFilter);
            ps.setObject(3, employeeId);
            ps.setObject(4, employeeId);
            List<TaskRow> rows = new ArrayList<>();
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    rows.add(new TaskRow(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4),
                            rs.getString(5), rs.getDate(6).toLocalDate(), rs.getString(7)));
                }
            }
            return rows;
        }
    }

    public long insertTask(Connection c, long roomId, HousekeepingTask.Type type, java.time.LocalDate date,
                           Long employeeId, String notes, long createdBy) throws SQLException {
        String sql = """
                INSERT INTO housekeeping_tasks (room_id, task_type, status, scheduled_date,
                                                assigned_employee_id, notes, created_by)
                VALUES (?, ?, 'PENDING', ?, ?, ?, ?)
                """;
        try (PreparedStatement ps = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, roomId);
            ps.setString(2, type.name());
            ps.setDate(3, Date.valueOf(date));
            ps.setObject(4, employeeId);
            ps.setString(5, notes);
            ps.setLong(6, createdBy);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                keys.next();
                return keys.getLong(1);
            }
        }
    }

    public Optional<HousekeepingTask> findTask(Connection c, long id) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT id, room_id, task_type, scheduled_date, assigned_employee_id, status, started_at, completed_at, notes "
                        + "FROM housekeeping_tasks WHERE id = ?")) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return Optional.empty();
                }
                HousekeepingTask t = new HousekeepingTask(rs.getLong("room_id"),
                        HousekeepingTask.Type.valueOf(rs.getString("task_type")), rs.getDate("scheduled_date").toLocalDate());
                t.setId(rs.getLong("id"));
                t.assignTo(Database.longOrNull(rs, "assigned_employee_id"));
                t.restoreStatus(HousekeepingTask.Status.valueOf(rs.getString("status")));
                t.setNotes(rs.getString("notes"));
                return Optional.of(t);
            }
        }
    }

    public void saveTask(Connection c, HousekeepingTask t, LocalDateTime startedAt, LocalDateTime completedAt)
            throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "UPDATE housekeeping_tasks SET status = ?, assigned_employee_id = ?, started_at = ?, completed_at = ? WHERE id = ?")) {
            ps.setString(1, t.getStatus().name());
            ps.setObject(2, t.getAssignedEmployeeId());
            ps.setTimestamp(3, startedAt == null ? null : Timestamp.valueOf(startedAt));
            ps.setTimestamp(4, completedAt == null ? null : Timestamp.valueOf(completedAt));
            ps.setLong(5, t.getId());
            ps.executeUpdate();
        }
    }

    /** Employee id linked to a login account, or empty when the user has no staff record. */
    public Optional<Long> employeeIdForUser(Connection c, long userId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT id FROM employees WHERE user_id = ?")) {
            ps.setLong(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(rs.getLong(1)) : Optional.empty();
            }
        }
    }

    public List<MaintenanceRow> listMaintenance(Connection c, boolean openOnly) throws SQLException {
        String sql = """
                SELECT m.id, rm.room_number, m.priority, m.status, m.description, m.created_at
                  FROM maintenance_requests m JOIN rooms rm ON rm.id = m.room_id
                 WHERE ? = 0 OR m.status <> 'RESOLVED'
                 ORDER BY FIELD(m.priority, 'URGENT','HIGH','MEDIUM','LOW'), m.created_at DESC
                """;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, openOnly ? 1 : 0);
            List<MaintenanceRow> rows = new ArrayList<>();
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    rows.add(new MaintenanceRow(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4),
                            rs.getString(5), rs.getTimestamp(6).toLocalDateTime()));
                }
            }
            return rows;
        }
    }

    public long insertMaintenance(Connection c, long roomId, MaintenanceRequest m, long reportedBy) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO maintenance_requests (room_id, reported_by, priority, description, status) VALUES (?, ?, ?, ?, 'OPEN')",
                Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, roomId);
            ps.setLong(2, reportedBy);
            ps.setString(3, m.getPriority().name());
            ps.setString(4, m.getDescription());
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                keys.next();
                return keys.getLong(1);
            }
        }
    }

    public void updateMaintenanceStatus(Connection c, long id, String status) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "UPDATE maintenance_requests SET status = ?, resolved_at = CASE WHEN ? = 'RESOLVED' THEN NOW() ELSE NULL END WHERE id = ?")) {
            ps.setString(1, status);
            ps.setString(2, status);
            ps.setLong(3, id);
            ps.executeUpdate();
        }
    }

    /** Room id and status for a maintenance request (used to take the room out of service). */
    public Optional<Long> roomIdForMaintenance(Connection c, long requestId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT room_id FROM maintenance_requests WHERE id = ?")) {
            ps.setLong(1, requestId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(rs.getLong(1)) : Optional.empty();
            }
        }
    }

    /** True when the room has an open URGENT or HIGH maintenance request. */
    public boolean hasOpenSeriousFault(Connection c, long roomId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("""
                SELECT COUNT(*) FROM maintenance_requests
                 WHERE room_id = ? AND status <> 'RESOLVED' AND priority IN ('URGENT','HIGH')
                """)) {
            ps.setLong(1, roomId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1) > 0;
            }
        }
    }

    /** Creates a MaintenanceRequest model from its row (used by the service for validation and mapping). */
    public static MaintenanceRequest toModel(long roomId, String priority, String description) throws ValidationException {
        return new MaintenanceRequest(roomId, MaintenanceRequest.Priority.valueOf(priority), description);
    }
}
```

## src/main/java/com/hotelmanagement/repository/InventoryRepository.java

```java
package com.hotelmanagement.repository;

import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.operations.InventoryItem;
import com.hotelmanagement.model.value.Money;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Inventory items, suppliers and stock movements. */
public final class InventoryRepository {

    /** Row for the inventory table. */
    public record ItemRow(long id, String sku, String name, String category, int quantity,
                          int reorderLevel, String supplier, Money unitCost) {
        public boolean lowStock() {
            return quantity <= reorderLevel;
        }
    }

    public List<ItemRow> listItems(Connection c, boolean lowStockOnly) throws SQLException {
        String sql = """
                SELECT i.id, i.sku, i.name, cat.name, i.quantity_on_hand, i.reorder_level, s.name, i.unit_cost
                  FROM inventory_items i
                  JOIN inventory_categories cat ON cat.id = i.category_id
                  LEFT JOIN suppliers s ON s.id = i.supplier_id
                 WHERE ? = 0 OR i.quantity_on_hand <= i.reorder_level
                 ORDER BY cat.name, i.name
                """;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, lowStockOnly ? 1 : 0);
            List<ItemRow> rows = new ArrayList<>();
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    rows.add(new ItemRow(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4),
                            rs.getInt(5), rs.getInt(6), rs.getString(7), Money.of(rs.getBigDecimal(8))));
                }
            }
            return rows;
        }
    }

    public Optional<InventoryItem> findBySku(Connection c, String sku) throws SQLException, ValidationException {
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT id, sku, name, unit, quantity_on_hand, reorder_level, unit_cost FROM inventory_items WHERE sku = ?")) {
            ps.setString(1, sku);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return Optional.empty();
                }
                InventoryItem item = new InventoryItem(rs.getString(2), rs.getString(3), rs.getString(4),
                        rs.getInt(5), rs.getInt(6), Money.of(rs.getBigDecimal(7)));
                item.setId(rs.getLong(1));
                return Optional.of(item);
            }
        }
    }

    public long insertItem(Connection c, InventoryItem item, long categoryId, Long supplierId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("""
                INSERT INTO inventory_items (sku, name, category_id, unit, quantity_on_hand, reorder_level, unit_cost, supplier_id)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, item.getSku());
            ps.setString(2, item.getName());
            ps.setLong(3, categoryId);
            ps.setString(4, item.getUnit());
            ps.setInt(5, item.getQuantityOnHand());
            ps.setInt(6, item.getReorderLevel());
            ps.setBigDecimal(7, item.getUnitCost().toBigDecimal());
            ps.setObject(8, supplierId);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                keys.next();
                return keys.getLong(1);
            }
        }
    }

    /** Writes the new quantity and records the movement. Both happen in the caller's transaction. */
    public void recordMovement(Connection c, long itemId, int newQuantity, String type, int quantity,
                               String reference, long userId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("UPDATE inventory_items SET quantity_on_hand = ? WHERE id = ?")) {
            ps.setInt(1, newQuantity);
            ps.setLong(2, itemId);
            ps.executeUpdate();
        }
        try (PreparedStatement ps = c.prepareStatement("""
                INSERT INTO stock_transactions (item_id, txn_type, quantity, reference, created_by)
                VALUES (?, ?, ?, ?, ?)
                """)) {
            ps.setLong(1, itemId);
            ps.setString(2, type);
            ps.setInt(3, quantity);
            ps.setString(4, reference);
            ps.setLong(5, userId);
            ps.executeUpdate();
        }
    }

    public long categoryId(Connection c, String name) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT id FROM inventory_categories WHERE name = ?")) {
            ps.setString(1, name);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getLong(1);
            }
        }
    }

    public List<String> categoryNames(Connection c) throws SQLException {
        List<String> names = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement("SELECT name FROM inventory_categories ORDER BY name");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                names.add(rs.getString(1));
            }
        }
        return names;
    }

    public Optional<Long> supplierId(Connection c, String name) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT id FROM suppliers WHERE name = ?")) {
            ps.setString(1, name);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(rs.getLong(1)) : Optional.empty();
            }
        }
    }

    public List<String> supplierNames(Connection c) throws SQLException {
        List<String> names = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement("SELECT name FROM suppliers WHERE active = 1 ORDER BY name");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                names.add(rs.getString(1));
            }
        }
        return names;
    }
}
```

## src/main/java/com/hotelmanagement/repository/ReportRepository.java

```java
package com.hotelmanagement.repository;

import com.hotelmanagement.model.room.RoomStatus;
import com.hotelmanagement.model.value.Money;

import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

/**
 * Read-only aggregate queries for the dashboard and reports. Every figure comes from
 * the database, never from constants (Phase 1, section 16, rule 4).
 */
public final class ReportRepository {

    /** One labelled number, e.g. a month and its revenue. */
    public record Point(String label, Money money, long count) {
    }

    /** Everything the dashboard shows, loaded in one call on a background thread. */
    public record DashboardSnapshot(Map<RoomStatus, Integer> roomCounts, long checkInsToday, long checkOutsToday,
                                    Money revenueThisMonth, Money pendingPayments,
                                    List<Point> monthlyRevenue, List<Point> occupancyLast7Days,
                                    List<String> recentReservations, List<String> recentActivity) {
    }

    public DashboardSnapshot dashboard(Connection c) throws SQLException {
        Map<RoomStatus, Integer> rooms = new RoomRepository().countByStatus(c);
        long checkIns = scalarCount(c, """
                SELECT COUNT(*) FROM reservations
                 WHERE check_in_date = CURDATE() AND status IN ('CONFIRMED','CHECKED_IN')
                """);
        long checkOuts = scalarCount(c, """
                SELECT COUNT(*) FROM reservations
                 WHERE check_out_date = CURDATE() AND status IN ('CHECKED_IN','CHECKED_OUT')
                """);
        Money revenueMonth = scalarMoney(c, """
                SELECT COALESCE(SUM(p.amount), 0) FROM payments p
                 WHERE p.status = 'COMPLETED'
                   AND YEAR(p.paid_at) = YEAR(CURDATE()) AND MONTH(p.paid_at) = MONTH(CURDATE())
                """);
        Money pending = scalarMoney(c, """
                SELECT COALESCE(SUM(balance_due), 0) FROM invoices WHERE status IN ('OPEN','PARTIALLY_PAID')
                """);
        List<Point> monthly = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement("""
                SELECT DATE_FORMAT(paid_at, '%Y-%m') AS m, SUM(amount)
                  FROM payments
                 WHERE status = 'COMPLETED' AND paid_at >= DATE_SUB(CURDATE(), INTERVAL 5 MONTH)
                 GROUP BY m ORDER BY m
                """); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                monthly.add(new Point(rs.getString(1), Money.of(rs.getBigDecimal(2)), 0));
            }
        }
        List<Point> occupancy = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement("""
                SELECT DATE_FORMAT(d.day, '%d %b'),
                       (SELECT COUNT(*) FROM room_nights n WHERE n.stay_date = d.day)
                  FROM (SELECT CURDATE() - INTERVAL 6 DAY AS day UNION ALL SELECT CURDATE() - INTERVAL 5 DAY
                        UNION ALL SELECT CURDATE() - INTERVAL 4 DAY UNION ALL SELECT CURDATE() - INTERVAL 3 DAY
                        UNION ALL SELECT CURDATE() - INTERVAL 2 DAY UNION ALL SELECT CURDATE() - INTERVAL 1 DAY
                        UNION ALL SELECT CURDATE()) d
                 ORDER BY d.day
                """); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                occupancy.add(new Point(rs.getString(1), Money.ZERO, rs.getLong(2)));
            }
        }
        List<String> recent = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement("""
                SELECT r.confirmation_number, g.full_name, r.status
                  FROM reservations r JOIN guests g ON g.id = r.guest_id
                 ORDER BY r.created_at DESC, r.id DESC LIMIT 6
                """); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                recent.add(rs.getString(1) + "  " + rs.getString(2) + "  [" + rs.getString(3) + "]");
            }
        }
        List<String> activity = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement("""
                SELECT created_at, username_snapshot, action, COALESCE(detail, '')
                  FROM audit_logs ORDER BY created_at DESC, id DESC LIMIT 8
                """); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                activity.add(rs.getTimestamp(1).toLocalDateTime().toString().replace('T', ' ').substring(0, 16)
                        + "  " + rs.getString(2) + "  " + rs.getString(3) + "  " + rs.getString(4));
            }
        }
        return new DashboardSnapshot(rooms, checkIns, checkOuts, revenueMonth, pending, monthly, occupancy, recent, activity);
    }

    /** Revenue per day between two dates (inclusive). */
    public List<Point> revenueByDay(Connection c, LocalDate from, LocalDate to) throws SQLException {
        return groupedPayments(c, "DATE(paid_at)", from, to);
    }

    /** Revenue per month between two dates (inclusive). */
    public List<Point> revenueByMonth(Connection c, LocalDate from, LocalDate to) throws SQLException {
        return groupedPayments(c, "DATE_FORMAT(paid_at, '%Y-%m')", from, to);
    }

    /** Payments grouped by method between two dates. */
    public List<Point> paymentsByMethod(Connection c, LocalDate from, LocalDate to) throws SQLException {
        List<Point> rows = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement("""
                SELECT method, SUM(amount), COUNT(*) FROM payments
                 WHERE status = 'COMPLETED' AND DATE(paid_at) BETWEEN ? AND ?
                 GROUP BY method ORDER BY method
                """)) {
            ps.setDate(1, Date.valueOf(from));
            ps.setDate(2, Date.valueOf(to));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    rows.add(new Point(rs.getString(1), Money.of(rs.getBigDecimal(2)), rs.getLong(3)));
                }
            }
        }
        return rows;
    }

    /** Occupancy per day: rooms holding a night divided by active rooms. */
    public List<Point> occupancy(Connection c, LocalDate from, LocalDate to) throws SQLException {
        List<Point> rows = new ArrayList<>();
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
            long held = scalarCountWithDate(c, "SELECT COUNT(*) FROM room_nights WHERE stay_date = ?", d);
            long active = scalarCount(c, "SELECT COUNT(*) FROM rooms WHERE active = 1");
            rows.add(new Point(d.toString(), Money.ZERO, active == 0 ? 0 : Math.round(held * 100.0 / active)));
        }
        return rows;
    }

    /** Completed-payment total in a date range. */
    public Money paymentTotal(Connection c, LocalDate from, LocalDate to) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT COALESCE(SUM(amount), 0) FROM payments WHERE status = 'COMPLETED' AND DATE(paid_at) BETWEEN ? AND ?")) {
            ps.setDate(1, Date.valueOf(from));
            ps.setDate(2, Date.valueOf(to));
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return Money.of(rs.getBigDecimal(1));
            }
        }
    }

    /** Invoices with money still owed, as text lines for the report. */
    public List<String> outstanding(Connection c) throws SQLException {
        List<String> lines = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement("""
                SELECT i.invoice_number, COALESCE(g.full_name, 'Walk-in'), i.total_amount, i.paid_amount, i.balance_due, i.status
                  FROM invoices i LEFT JOIN guests g ON g.id = i.guest_id
                 WHERE i.status IN ('OPEN','PARTIALLY_PAID')
                 ORDER BY i.balance_due DESC
                """); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                lines.add(rs.getString(1) + "," + rs.getString(2) + "," + rs.getBigDecimal(3) + ","
                        + rs.getBigDecimal(4) + "," + rs.getBigDecimal(5) + "," + rs.getString(6));
            }
        }
        return lines;
    }

    /** Inventory items at or below reorder level, as CSV-ready lines. */
    public List<String> lowStock(Connection c) throws SQLException {
        List<String> lines = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement("""
                SELECT sku, name, quantity_on_hand, reorder_level FROM inventory_items
                 WHERE quantity_on_hand <= reorder_level ORDER BY sku
                """); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                lines.add(rs.getString(1) + "," + rs.getString(2) + "," + rs.getInt(3) + "," + rs.getInt(4));
            }
        }
        return lines;
    }

    /** Attendance counts by status for a date range. */
    public Map<String, Long> attendanceSummary(Connection c, LocalDate from, LocalDate to) throws SQLException {
        Map<String, Long> counts = new java.util.TreeMap<>();
        try (PreparedStatement ps = c.prepareStatement("""
                SELECT status, COUNT(*) FROM attendance WHERE work_date BETWEEN ? AND ? GROUP BY status
                """)) {
            ps.setDate(1, Date.valueOf(from));
            ps.setDate(2, Date.valueOf(to));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    counts.put(rs.getString(1), rs.getLong(2));
                }
            }
        }
        return counts;
    }

    /** Reservations in a date range: confirmation, guest, dates, status. */
    public List<String> bookingHistory(Connection c, LocalDate from, LocalDate to) throws SQLException {
        List<String> lines = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement("""
                SELECT r.confirmation_number, g.full_name, r.check_in_date, r.check_out_date, r.status
                  FROM reservations r JOIN guests g ON g.id = r.guest_id
                 WHERE r.check_in_date BETWEEN ? AND ?
                 ORDER BY r.check_in_date
                """)) {
            ps.setDate(1, Date.valueOf(from));
            ps.setDate(2, Date.valueOf(to));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    lines.add(rs.getString(1) + "," + rs.getString(2) + "," + rs.getDate(3) + ","
                            + rs.getDate(4) + "," + rs.getString(5));
                }
            }
        }
        return lines;
    }

    /** Count of each room status, as an EnumMap for a stable order. */
    public EnumMap<RoomStatus, Integer> roomStatusCounts(Connection c) throws SQLException {
        return new EnumMap<>(new RoomRepository().countByStatus(c));
    }

    private List<Point> groupedPayments(Connection c, String groupExpr, LocalDate from, LocalDate to)
            throws SQLException {
        List<Point> rows = new ArrayList<>();
        String sql = "SELECT " + groupExpr + " AS grp, SUM(amount), COUNT(*) FROM payments "
                + "WHERE status = 'COMPLETED' AND DATE(paid_at) BETWEEN ? AND ? GROUP BY grp ORDER BY grp";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setDate(1, Date.valueOf(from));
            ps.setDate(2, Date.valueOf(to));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    rows.add(new Point(String.valueOf(rs.getObject(1)), Money.of(rs.getBigDecimal(2)), rs.getLong(3)));
                }
            }
        }
        return rows;
    }

    private long scalarCount(Connection c, String sql) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            rs.next();
            return rs.getLong(1);
        }
    }

    private long scalarCountWithDate(Connection c, String sql, LocalDate day) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setDate(1, Date.valueOf(day));
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getLong(1);
            }
        }
    }

    private Money scalarMoney(Connection c, String sql) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            rs.next();
            return Money.of(rs.getBigDecimal(1));
        }
    }
}
```

## src/main/java/com/hotelmanagement/repository/ReservationRepository.java

```java
package com.hotelmanagement.repository;

import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.operations.Reservation;
import com.hotelmanagement.model.operations.ReservationStatus;
import com.hotelmanagement.model.value.DateRange;
import com.hotelmanagement.model.value.Money;

import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Reservations, their rooms and their room-nights. Writes are called inside a
 * service transaction that has already locked the rooms (ADR-0002).
 */
public final class ReservationRepository {

    /** Row for the reservations table screen. */
    public record Summary(long id, String confirmationNumber, String guestName, String rooms,
                          LocalDate checkIn, LocalDate checkOut, ReservationStatus status) {
    }

    /** Number of room-nights already held in the range for the given rooms. Used for the conflict check. */
    public int countHeldNights(Connection c, List<Long> roomIds, DateRange range) throws SQLException {
        if (roomIds.isEmpty()) {
            return 0;
        }
        String placeholders = roomIds.stream().map(id -> "?").collect(Collectors.joining(","));
        // FOR SHARE is a locking read: it sees the latest committed nights, not the snapshot taken
        // earlier in the transaction. Without it, a booking that waited for the room lock could miss
        // the winner's nights and fail on the primary key instead of being refused cleanly.
        String sql = "SELECT COUNT(*) FROM room_nights WHERE room_id IN (" + placeholders + ")"
                + " AND stay_date >= ? AND stay_date < ? FOR SHARE";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            int i = 1;
            for (Long id : roomIds) {
                ps.setLong(i++, id);
            }
            ps.setDate(i++, Date.valueOf(range.getStart()));
            ps.setDate(i, Date.valueOf(range.getEnd()));
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    /** Inserts the reservation, its rooms and its room-nights. Returns the new id. */
    public long insert(Connection c, Reservation r, long createdBy, Money discountAmount) throws SQLException {
        String sql = """
                INSERT INTO reservations (confirmation_number, guest_id, check_in_date, check_out_date, status,
                       adults, children, discount_type, discount_value, discount_amount, special_requests, created_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
        try (PreparedStatement ps = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, "TMP-" + System.nanoTime());   // replaced below with the id-based number
            ps.setLong(2, r.getGuestId());
            ps.setDate(3, Date.valueOf(r.getStay().getStart()));
            ps.setDate(4, Date.valueOf(r.getStay().getEnd()));
            ps.setString(5, r.getStatus().name());
            ps.setInt(6, r.getAdults());
            ps.setInt(7, r.getChildren());
            ps.setString(8, r.getDiscountType().name());
            ps.setBigDecimal(9, r.getDiscountValue());
            ps.setBigDecimal(10, discountAmount.toBigDecimal());
            ps.setString(11, r.getSpecialRequests());
            ps.setLong(12, createdBy);
            ps.executeUpdate();
            long id;
            try (ResultSet keys = ps.getGeneratedKeys()) {
                keys.next();
                id = keys.getLong(1);
            }
            r.setId(id);
        }
        try (PreparedStatement ps = c.prepareStatement(
                "UPDATE reservations SET confirmation_number = CONCAT('HMS-', DATE_FORMAT(CURDATE(), '%Y%m%d'), '-', LPAD(id, 4, '0')) WHERE id = ?")) {
            ps.setLong(1, r.getId());
            ps.executeUpdate();
        }
        insertRooms(c, r);
        insertNights(c, r.getId(), r.getRooms().stream().map(Reservation.RoomLine::roomId).toList(), r.getStay());
        return r.getId();
    }

    public void updateStatus(Connection c, long reservationId, ReservationStatus status, String cancellationReason)
            throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "UPDATE reservations SET status = ?, cancellation_reason = ? WHERE id = ?")) {
            ps.setString(1, status.name());
            ps.setString(2, cancellationReason);
            ps.setLong(3, reservationId);
            ps.executeUpdate();
        }
    }

    /** Moves the stay to new dates: rewrites the reservation and its room-nights. Availability must be checked first. */
    public void replaceStay(Connection c, long reservationId, DateRange range) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "UPDATE reservations SET check_in_date = ?, check_out_date = ? WHERE id = ?")) {
            ps.setDate(1, Date.valueOf(range.getStart()));
            ps.setDate(2, Date.valueOf(range.getEnd()));
            ps.setLong(3, reservationId);
            ps.executeUpdate();
        }
        releaseNights(c, reservationId);
        List<Long> roomIds = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT room_id FROM reservation_rooms WHERE reservation_id = ?")) {
            ps.setLong(1, reservationId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    roomIds.add(rs.getLong(1));
                }
            }
        }
        insertNights(c, reservationId, roomIds, range);
    }

    public void releaseNights(Connection c, long reservationId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("DELETE FROM room_nights WHERE reservation_id = ?")) {
            ps.setLong(1, reservationId);
            ps.executeUpdate();
        }
    }

    public Optional<Reservation> findById(Connection c, long id) throws SQLException, ValidationException {
        return load(c, "r.id = ?", id);
    }

    public Optional<Reservation> findByConfirmation(Connection c, String confirmation)
            throws SQLException, ValidationException {
        return load(c, "r.confirmation_number = ?", confirmation);
    }

    public List<Reservation> findByGuest(Connection c, long guestId) throws SQLException, ValidationException {
        List<Reservation> list = new ArrayList<>();
        for (long id : idsWhere(c, "r.guest_id = ?", guestId)) {
            findById(c, id).ifPresent(list::add);
        }
        return list;
    }

    /** Table rows for the reservations screen. Filters are optional. */
    public List<Summary> list(Connection c, ReservationStatus status, String text)
            throws SQLException {
        String sql = """
                SELECT r.id, r.confirmation_number, g.full_name, r.check_in_date, r.check_out_date, r.status,
                       (SELECT GROUP_CONCAT(rm.room_number ORDER BY rm.room_number SEPARATOR ', ')
                          FROM reservation_rooms rr JOIN rooms rm ON rm.id = rr.room_id
                         WHERE rr.reservation_id = r.id) AS rooms
                  FROM reservations r JOIN guests g ON g.id = r.guest_id
                 WHERE (? IS NULL OR r.status = ?)
                   AND (? IS NULL OR r.confirmation_number LIKE ? OR g.full_name LIKE ?)
                 ORDER BY r.check_in_date DESC, r.id DESC
                 LIMIT 500
                """;
        String like = text == null || text.isBlank() ? null : "%" + text.trim() + "%";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            String s = status == null ? null : status.name();
            ps.setString(1, s);
            ps.setString(2, s);
            ps.setString(3, like);
            ps.setString(4, like);
            ps.setString(5, like);
            List<Summary> out = new ArrayList<>();
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(new Summary(rs.getLong("id"), rs.getString("confirmation_number"),
                            rs.getString("full_name"), rs.getString("rooms"),
                            rs.getDate("check_in_date").toLocalDate(), rs.getDate("check_out_date").toLocalDate(),
                            ReservationStatus.valueOf(rs.getString("status"))));
                }
            }
            return out;
        }
    }

    public void recordCheckIn(Connection c, long reservationId, long userId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO check_ins (reservation_id, checked_in_by, id_verified) VALUES (?, ?, 1)")) {
            ps.setLong(1, reservationId);
            ps.setLong(2, userId);
            ps.executeUpdate();
        }
    }

    public void recordCheckOut(Connection c, long reservationId, long invoiceId, long userId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO check_outs (reservation_id, invoice_id, checked_out_by) VALUES (?, ?, ?)")) {
            ps.setLong(1, reservationId);
            ps.setLong(2, invoiceId);
            ps.setLong(3, userId);
            ps.executeUpdate();
        }
    }

    /** The reservation that holds the room tonight, if any (used to post room-service charges). */
    public Optional<Long> activeReservationForRoomToday(Connection c, long roomId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("""
                SELECT rn.reservation_id FROM room_nights rn
                  JOIN reservations r ON r.id = rn.reservation_id
                 WHERE rn.room_id = ? AND rn.stay_date = CURDATE() AND r.status = 'CHECKED_IN'
                 LIMIT 1
                """)) {
            ps.setLong(1, roomId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(rs.getLong(1)) : Optional.empty();
            }
        }
    }

    /** Confirmed bookings whose arrival date has passed without check-in. */
    public List<Long> overdueArrivals(Connection c) throws SQLException {
        List<Long> ids = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT id FROM reservations WHERE status = 'CONFIRMED' AND check_in_date < CURDATE()");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                ids.add(rs.getLong(1));
            }
        }
        return ids;
    }

    private void insertRooms(Connection c, Reservation r) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO reservation_rooms (reservation_id, room_id, nightly_rate) VALUES (?, ?, ?)")) {
            for (Reservation.RoomLine line : r.getRooms()) {
                ps.setLong(1, r.getId());
                ps.setLong(2, line.roomId());
                ps.setBigDecimal(3, line.nightlyRate().toBigDecimal());
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }

    private void insertNights(Connection c, long reservationId, List<Long> roomIds, DateRange range)
            throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO room_nights (room_id, stay_date, reservation_id) VALUES (?, ?, ?)")) {
            for (Long roomId : roomIds) {
                for (LocalDate d = range.getStart(); d.isBefore(range.getEnd()); d = d.plusDays(1)) {
                    ps.setLong(1, roomId);
                    ps.setDate(2, Date.valueOf(d));
                    ps.setLong(3, reservationId);
                    ps.addBatch();
                }
            }
            ps.executeBatch();
        }
    }

    private List<Long> idsWhere(Connection c, String where, Object value) throws SQLException {
        List<Long> ids = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement("SELECT r.id FROM reservations r WHERE " + where
                + " ORDER BY r.check_in_date DESC")) {
            ps.setObject(1, value);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    ids.add(rs.getLong(1));
                }
            }
        }
        return ids;
    }

    private Optional<Reservation> load(Connection c, String where, Object value)
            throws SQLException, ValidationException {
        String sql = """
                SELECT r.id, r.confirmation_number, r.guest_id, r.check_in_date, r.check_out_date, r.status,
                       r.adults, r.children, r.discount_type, r.discount_value, r.special_requests,
                       r.cancellation_reason, r.created_at
                  FROM reservations r WHERE
                """ + where;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setObject(1, value);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return Optional.empty();
                }
                Reservation r = new Reservation(rs.getString("confirmation_number"), rs.getLong("guest_id"),
                        new DateRange(rs.getDate("check_in_date").toLocalDate(),
                                rs.getDate("check_out_date").toLocalDate()));
                r.setId(rs.getLong("id"));
                r.setCreatedAt(rs.getTimestamp("created_at").toLocalDateTime());
                r.restoreStatus(ReservationStatus.valueOf(rs.getString("status")));
                r.setGuests(rs.getInt("adults"), rs.getInt("children"));
                r.setDiscount(Reservation.DiscountType.valueOf(rs.getString("discount_type")),
                        rs.getBigDecimal("discount_value"));
                r.setSpecialRequests(rs.getString("special_requests"));
                r.setCancellationReason(rs.getString("cancellation_reason"));
                r.restoreRooms(loadRooms(c, r.getId()));
                return Optional.of(r);
            }
        }
    }

    private List<Reservation.RoomLine> loadRooms(Connection c, long reservationId) throws SQLException {
        List<Reservation.RoomLine> lines = new ArrayList<>();
        String sql = """
                SELECT rr.room_id, rm.room_number, rr.nightly_rate
                  FROM reservation_rooms rr JOIN rooms rm ON rm.id = rr.room_id
                 WHERE rr.reservation_id = ? ORDER BY rm.room_number
                """;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setLong(1, reservationId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    lines.add(new Reservation.RoomLine(rs.getLong("room_id"), rs.getString("room_number"),
                            Money.of(rs.getBigDecimal("nightly_rate"))));
                }
            }
        }
        return lines;
    }
}
```

## src/main/java/com/hotelmanagement/repository/RestaurantRepository.java

```java
package com.hotelmanagement.repository;

import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.operations.RestaurantOrder;
import com.hotelmanagement.model.value.Money;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Menu, restaurant orders and their lines. */
public final class RestaurantRepository {

    /** Menu row for the menu screen and the order form. */
    public record MenuRow(long id, String category, String name, Money price, boolean available) {
    }

    /** Order row for the orders table. */
    public record OrderRow(long id, String orderNumber, String location, String status,
                           Money total, boolean posted, LocalDateTime placedAt) {
    }

    public List<MenuRow> menu(Connection c, boolean availableOnly) throws SQLException {
        String sql = """
                SELECT mi.id, mc.name AS category, mi.name, mi.price, mi.available
                  FROM menu_items mi JOIN menu_categories mc ON mc.id = mi.category_id
                 WHERE ? = 0 OR mi.available = 1
                 ORDER BY mc.sort_order, mi.name
                """;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, availableOnly ? 1 : 0);
            List<MenuRow> rows = new ArrayList<>();
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    rows.add(new MenuRow(rs.getLong(1), rs.getString(2), rs.getString(3),
                            Money.of(rs.getBigDecimal(4)), rs.getBoolean(5)));
                }
            }
            return rows;
        }
    }

    public Optional<MenuRow> findMenuItem(Connection c, long id) throws SQLException {
        return menu(c, false).stream().filter(m -> m.id() == id).findFirst();
    }

    public void setMenuAvailability(Connection c, long id, boolean available) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("UPDATE menu_items SET available = ? WHERE id = ?")) {
            ps.setBoolean(1, available);
            ps.setLong(2, id);
            ps.executeUpdate();
        }
    }

    public long insertOrder(Connection c, RestaurantOrder order, long placedBy) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("""
                INSERT INTO restaurant_orders (order_number, room_id, table_label, status, total_amount, placed_by)
                VALUES (?, ?, ?, 'PLACED', 0, ?)
                """, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, "TMP-" + System.nanoTime());
            ps.setObject(2, order.getRoomId());
            ps.setString(3, order.getTableLabel());
            ps.setLong(4, placedBy);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                keys.next();
                order.setId(keys.getLong(1));
            }
        }
        try (PreparedStatement ps = c.prepareStatement(
                "UPDATE restaurant_orders SET order_number = CONCAT('ORD-', DATE_FORMAT(CURDATE(), '%Y%m%d'), '-', LPAD(id, 4, '0')) WHERE id = ?")) {
            ps.setLong(1, order.getId());
            ps.executeUpdate();
        }
        return order.getId();
    }

    public void insertLine(Connection c, long orderId, long menuItemId, RestaurantOrder.Line line) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("""
                INSERT INTO restaurant_order_items (order_id, menu_item_id, item_name_snapshot, quantity, unit_price, line_total)
                VALUES (?, ?, ?, ?, ?, ?)
                """)) {
            ps.setLong(1, orderId);
            ps.setLong(2, menuItemId);
            ps.setString(3, line.name());
            ps.setInt(4, line.quantity());
            ps.setBigDecimal(5, line.unitPrice().toBigDecimal());
            ps.setBigDecimal(6, line.total().toBigDecimal());
            ps.executeUpdate();
        }
    }

    public void saveOrderState(Connection c, long orderId, String status, Money total, boolean posted)
            throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("""
                UPDATE restaurant_orders SET status = ?, total_amount = ?, posted_to_invoice = ?,
                       served_at = CASE WHEN ? = 'SERVED' THEN NOW() ELSE served_at END
                 WHERE id = ?
                """)) {
            ps.setString(1, status);
            ps.setBigDecimal(2, total.toBigDecimal());
            ps.setBoolean(3, posted);
            ps.setString(4, status);
            ps.setLong(5, orderId);
            ps.executeUpdate();
        }
    }

    public Optional<RestaurantOrder> findOrder(Connection c, long orderId) throws SQLException, ValidationException {
        String sql = """
                SELECT o.id, o.order_number, o.room_id, o.table_label, o.status, o.posted_to_invoice
                  FROM restaurant_orders o WHERE o.id = ?
                """;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setLong(1, orderId);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return Optional.empty();
                }
                RestaurantOrder order = new RestaurantOrder(rs.getString("order_number"),
                        Database.longOrNull(rs, "room_id"), rs.getString("table_label"));
                order.setId(rs.getLong("id"));
                order.restoreStatus(RestaurantOrder.Status.valueOf(rs.getString("status")));
                order.restorePosted(rs.getBoolean("posted_to_invoice"));
                order.restoreLines(loadLines(c, orderId));
                return Optional.of(order);
            }
        }
    }

    public List<OrderRow> listOrders(Connection c, String status) throws SQLException {
        String sql = """
                SELECT o.id, o.order_number,
                       COALESCE(CONCAT('Room ', rm.room_number), CONCAT('Table ', o.table_label)) AS location,
                       o.status, o.total_amount, o.posted_to_invoice, o.placed_at
                  FROM restaurant_orders o LEFT JOIN rooms rm ON rm.id = o.room_id
                 WHERE (? IS NULL OR o.status = ?)
                 ORDER BY o.placed_at DESC, o.id DESC
                 LIMIT 300
                """;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, status);
            ps.setString(2, status);
            List<OrderRow> rows = new ArrayList<>();
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    rows.add(new OrderRow(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4),
                            Money.of(rs.getBigDecimal(5)), rs.getBoolean(6), rs.getTimestamp(7).toLocalDateTime()));
                }
            }
            return rows;
        }
    }

    private List<RestaurantOrder.Line> loadLines(Connection c, long orderId) throws SQLException {
        List<RestaurantOrder.Line> lines = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT menu_item_id, item_name_snapshot, quantity, unit_price FROM restaurant_order_items WHERE order_id = ? ORDER BY id")) {
            ps.setLong(1, orderId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    lines.add(new RestaurantOrder.Line(rs.getLong(1), rs.getString(2), rs.getInt(3),
                            Money.of(rs.getBigDecimal(4))));
                }
            }
        }
        return lines;
    }
}
```

## src/main/java/com/hotelmanagement/repository/RoleRepository.java

```java
package com.hotelmanagement.repository;

import com.hotelmanagement.model.Permission;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.EnumSet;
import java.util.Set;

/** Reads and replaces the permissions held by a role (role_permissions). */
public final class RoleRepository {

    public Set<Permission> grantedPermissions(Connection c, String roleCode) throws SQLException {
        Set<Permission> set = EnumSet.noneOf(Permission.class);
        try (PreparedStatement ps = c.prepareStatement("""
                SELECT p.code FROM role_permissions rp
                  JOIN roles r ON r.id = rp.role_id
                  JOIN permissions p ON p.id = rp.permission_id
                 WHERE r.code = ?
                """)) {
            ps.setString(1, roleCode);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    set.add(Permission.valueOf(rs.getString(1)));
                }
            }
        }
        return set;
    }

    /** Removes the role's current permissions and inserts the chosen ones. Runs in the caller's transaction. */
    public void replacePermissions(Connection c, String roleCode, Set<Permission> permissions) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "DELETE FROM role_permissions WHERE role_id = (SELECT id FROM roles WHERE code = ?)")) {
            ps.setString(1, roleCode);
            ps.executeUpdate();
        }
        for (Permission p : permissions) {
            try (PreparedStatement ps = c.prepareStatement("""
                    INSERT INTO role_permissions (role_id, permission_id)
                    SELECT r.id, p.id FROM roles r, permissions p WHERE r.code = ? AND p.code = ?
                    """)) {
                ps.setString(1, roleCode);
                ps.setString(2, p.name());
                ps.executeUpdate();
            }
        }
    }
}
```

## src/main/java/com/hotelmanagement/repository/RoomRepository.java

```java
package com.hotelmanagement.repository;

import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.room.Room;
import com.hotelmanagement.model.room.RoomCategory;
import com.hotelmanagement.model.room.RoomFactory;
import com.hotelmanagement.model.room.RoomStatus;
import com.hotelmanagement.model.value.DateRange;
import com.hotelmanagement.model.value.Money;

import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/** Room queries and writes. Availability is checked against room_nights (ADR-0002). */
public final class RoomRepository {

    private static final String SELECT_ROOM = """
            SELECT r.id, r.room_number, r.floor, rt.code AS category_code, r.capacity,
                   r.bed_configuration, r.price_per_night, r.status, r.active, r.description, r.created_at
              FROM rooms r JOIN room_types rt ON rt.id = r.room_type_id
            """;

    public List<Room> findAll(Connection c, boolean includeInactive) throws SQLException, ValidationException {
        String sql = SELECT_ROOM + (includeInactive ? "" : " WHERE r.active = 1") + " ORDER BY r.room_number";
        return query(c, sql);
    }

    public Optional<Room> findById(Connection c, long id) throws SQLException, ValidationException {
        List<Room> rooms = query(c, SELECT_ROOM + " WHERE r.id = ?", id);
        return rooms.stream().findFirst();
    }

    public Optional<Room> findByNumber(Connection c, String roomNumber) throws SQLException, ValidationException {
        return query(c, SELECT_ROOM + " WHERE r.room_number = ?", roomNumber).stream().findFirst();
    }

    /**
     * Rooms free for every night in the range. Excludes inactive rooms, rooms under
     * maintenance, and rooms with any room-night in the range.
     */
    public List<Room> findAvailable(Connection c, DateRange range, RoomCategory category, int minCapacity)
            throws SQLException, ValidationException {
        String sql = SELECT_ROOM + """
                 WHERE r.active = 1
                   AND r.status <> 'MAINTENANCE'
                   AND r.capacity >= ?
                   AND (? IS NULL OR rt.code = ?)
                   AND NOT EXISTS (
                         SELECT 1 FROM room_nights n
                          WHERE n.room_id = r.id AND n.stay_date >= ? AND n.stay_date < ?)
                 ORDER BY r.room_number
                """;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            String code = category == null ? null : category.name();
            ps.setInt(1, minCapacity);
            ps.setString(2, code);
            ps.setString(3, code);
            ps.setDate(4, Date.valueOf(range.getStart()));
            ps.setDate(5, Date.valueOf(range.getEnd()));
            return readRooms(ps.executeQuery());
        }
    }

    /**
     * Locks the given room rows until the transaction ends. Rows are locked in ascending
     * id order to avoid deadlocks between concurrent bookings (ADR-0002).
     */
    public void lockForBooking(Connection c, List<Long> roomIds) throws SQLException {
        List<Long> ordered = roomIds.stream().sorted().distinct().collect(Collectors.toList());
        String placeholders = ordered.stream().map(id -> "?").collect(Collectors.joining(","));
        String sql = "SELECT id FROM rooms WHERE id IN (" + placeholders + ") ORDER BY id FOR UPDATE";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            for (int i = 0; i < ordered.size(); i++) {
                ps.setLong(i + 1, ordered.get(i));
            }
            try (ResultSet rs = ps.executeQuery()) {
                int locked = 0;
                while (rs.next()) {
                    locked++;
                }
                if (locked != ordered.size()) {
                    throw new SQLException("One or more rooms no longer exist", "45000", 1001);
                }
            }
        }
    }

    public void updateStatus(Connection c, long roomId, RoomStatus status) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("UPDATE rooms SET status = ? WHERE id = ?")) {
            ps.setString(1, status.name());
            ps.setLong(2, roomId);
            ps.executeUpdate();
        }
    }

    public void setActive(Connection c, long roomId, boolean active) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("UPDATE rooms SET active = ? WHERE id = ?")) {
            ps.setBoolean(1, active);
            ps.setLong(2, roomId);
            ps.executeUpdate();
        }
    }

    public long insert(Connection c, Room room, long roomTypeId) throws SQLException {
        String sql = """
                INSERT INTO rooms (room_number, floor, room_type_id, capacity, bed_configuration,
                                   price_per_night, status, active, description)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
        try (PreparedStatement ps = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, room.getRoomNumber());
            ps.setInt(2, room.getFloor());
            ps.setLong(3, roomTypeId);
            ps.setInt(4, room.getCapacity());
            ps.setString(5, room.getBedConfiguration());
            ps.setBigDecimal(6, room.getPricePerNight().toBigDecimal());
            ps.setString(7, room.getStatus().name());
            ps.setBoolean(8, room.isActive());
            ps.setString(9, room.getDescription());
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                keys.next();
                room.setId(keys.getLong(1));
                return room.getId();
            }
        }
    }

    public void update(Connection c, Room room, long roomTypeId) throws SQLException {
        String sql = """
                UPDATE rooms SET room_number = ?, floor = ?, room_type_id = ?, capacity = ?,
                       bed_configuration = ?, price_per_night = ?, active = ?, description = ?
                 WHERE id = ?
                """;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, room.getRoomNumber());
            ps.setInt(2, room.getFloor());
            ps.setLong(3, roomTypeId);
            ps.setInt(4, room.getCapacity());
            ps.setString(5, room.getBedConfiguration());
            ps.setBigDecimal(6, room.getPricePerNight().toBigDecimal());
            ps.setBoolean(7, room.isActive());
            ps.setString(8, room.getDescription());
            ps.setLong(9, room.getId());
            ps.executeUpdate();
        }
    }

    public long roomTypeId(Connection c, RoomCategory category) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT id FROM room_types WHERE code = ?")) {
            ps.setString(1, category.name());
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getLong(1);
            }
        }
    }

    /** Room counts by status for the dashboard. Every status is present, even at zero. */
    public Map<RoomStatus, Integer> countByStatus(Connection c) throws SQLException {
        Map<RoomStatus, Integer> counts = new EnumMap<>(RoomStatus.class);
        for (RoomStatus s : RoomStatus.values()) {
            counts.put(s, 0);
        }
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT status, COUNT(*) FROM rooms WHERE active = 1 GROUP BY status");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                counts.put(RoomStatus.valueOf(rs.getString(1)), rs.getInt(2));
            }
        }
        return counts;
    }

    /** Fills in the amenities of each room with one query. */
    public void attachAmenities(Connection c, List<Room> rooms) throws SQLException {
        Map<Long, List<String>> byRoom = new java.util.HashMap<>();
        try (PreparedStatement ps = c.prepareStatement("""
                SELECT m.room_id, a.name FROM room_amenity_map m JOIN room_amenities a ON a.id = m.amenity_id
                 ORDER BY a.name
                """); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                byRoom.computeIfAbsent(rs.getLong(1), k -> new ArrayList<>()).add(rs.getString(2));
            }
        }
        for (Room room : rooms) {
            room.setAmenities(byRoom.getOrDefault(room.getId(), List.of()));
        }
    }

    /** Replaces a room's amenities. Unknown names are added to the catalogue first. */
    public void saveAmenities(Connection c, long roomId, List<String> names) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("DELETE FROM room_amenity_map WHERE room_id = ?")) {
            ps.setLong(1, roomId);
            ps.executeUpdate();
        }
        for (String name : names) {
            try (PreparedStatement ps = c.prepareStatement("INSERT IGNORE INTO room_amenities (name) VALUES (?)")) {
                ps.setString(1, name);
                ps.executeUpdate();
            }
            try (PreparedStatement ps = c.prepareStatement("""
                    INSERT IGNORE INTO room_amenity_map (room_id, amenity_id)
                    SELECT ?, id FROM room_amenities WHERE name = ?
                    """)) {
                ps.setLong(1, roomId);
                ps.setString(2, name);
                ps.executeUpdate();
            }
        }
    }

    /** Names in the amenity catalogue, for suggestions. */
    public List<String> amenityCatalogue(Connection c) throws SQLException {
        List<String> names = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement("SELECT name FROM room_amenities ORDER BY name");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                names.add(rs.getString(1));
            }
        }
        return names;
    }

    public void insertImage(Connection c, long roomId, String filePath, String caption) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO room_images (room_id, file_path, caption, sort_order) "
                        + "VALUES (?, ?, ?, (SELECT COALESCE(MAX(i.sort_order), 0) + 1 FROM room_images i WHERE i.room_id = ?))")) {
            ps.setLong(1, roomId);
            ps.setString(2, filePath);
            ps.setString(3, caption);
            ps.setLong(4, roomId);
            ps.executeUpdate();
        }
    }

    public List<String> imagePaths(Connection c, long roomId) throws SQLException {
        List<String> paths = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT file_path FROM room_images WHERE room_id = ? ORDER BY sort_order")) {
            ps.setLong(1, roomId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    paths.add(rs.getString(1));
                }
            }
        }
        return paths;
    }

    private List<Room> query(Connection c, String sql, Object... params) throws SQLException, ValidationException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) {
                ps.setObject(i + 1, params[i]);
            }
            return readRooms(ps.executeQuery());
        }
    }

    private List<Room> readRooms(ResultSet rs) throws SQLException, ValidationException {
        List<Room> rooms = new ArrayList<>();
        try (rs) {
            while (rs.next()) {
                RoomCategory category = RoomCategory.fromCode(rs.getString("category_code"));
                Room room = RoomFactory.create(category, rs.getString("room_number"), rs.getInt("floor"),
                        Money.of(rs.getBigDecimal("price_per_night")));
                room.setId(rs.getLong("id"));
                room.setCapacity(rs.getInt("capacity"));
                room.setBedConfiguration(rs.getString("bed_configuration"));
                room.restoreStatus(RoomStatus.valueOf(rs.getString("status")));
                room.setActive(rs.getBoolean("active"));
                room.setDescription(rs.getString("description"));
                room.setCreatedAt(rs.getTimestamp("created_at").toLocalDateTime());
                rooms.add(room);
            }
        }
        return rooms;
    }
}
```

## src/main/java/com/hotelmanagement/repository/StaffRepository.java

```java
package com.hotelmanagement.repository;

import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.operations.Employee;
import com.hotelmanagement.model.value.Money;

import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** Employees, attendance, leave and performance. Salary is read only by roles with SALARY_VIEW. */
public final class StaffRepository {

    /** Employee row. Salary is null when the caller lacks SALARY_VIEW. */
    public record EmployeeRow(long id, String name, String department, String designation,
                              Money salary, LocalDate joinedOn, String status) {
    }

    /** Pending or decided leave request. */
    public record LeaveRow(long id, String employee, String type, LocalDate start, LocalDate end,
                           String status, String reason) {
    }

    public List<EmployeeRow> listEmployees(Connection c, boolean includeSalary) throws SQLException {
        String sql = """
                SELECT e.id, e.full_name, d.name, e.designation, e.monthly_salary, e.joined_on, e.status
                  FROM employees e JOIN departments d ON d.id = e.department_id
                 ORDER BY d.name, e.full_name
                """;
        List<EmployeeRow> rows = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                Money salary = includeSalary ? Money.of(rs.getBigDecimal(5)) : null;
                rows.add(new EmployeeRow(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4),
                        salary, rs.getDate(6).toLocalDate(), rs.getString(7)));
            }
        }
        return rows;
    }

    public long insertEmployee(Connection c, Employee e, long departmentId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("""
                INSERT INTO employees (user_id, department_id, full_name, designation, monthly_salary, joined_on, status)
                VALUES (?, ?, ?, ?, ?, ?, 'ACTIVE')
                """, Statement.RETURN_GENERATED_KEYS)) {
            ps.setObject(1, e.getUserId());
            ps.setLong(2, departmentId);
            ps.setString(3, e.getFullName());
            ps.setString(4, e.getDesignation());
            ps.setBigDecimal(5, e.getMonthlySalary().toBigDecimal());
            ps.setDate(6, Date.valueOf(e.getJoinedOn()));
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                keys.next();
                return keys.getLong(1);
            }
        }
    }

    public long departmentId(Connection c, String name) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT id FROM departments WHERE name = ?")) {
            ps.setString(1, name);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getLong(1);
            }
        }
    }

    public List<String> departmentNames(Connection c) throws SQLException {
        List<String> names = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement("SELECT name FROM departments ORDER BY name");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                names.add(rs.getString(1));
            }
        }
        return names;
    }

    /** Creates or replaces today's attendance for an employee (one row per day, enforced by a unique key). */
    public void upsertAttendance(Connection c, long employeeId, LocalDate day, String status) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("""
                INSERT INTO attendance (employee_id, work_date, check_in_time, status)
                VALUES (?, ?, CASE WHEN ? IN ('PRESENT','LATE') THEN NOW() ELSE NULL END, ?)
                ON DUPLICATE KEY UPDATE status = VALUES(status),
                       check_in_time = VALUES(check_in_time)
                """)) {
            ps.setLong(1, employeeId);
            ps.setDate(2, Date.valueOf(day));
            ps.setString(3, status);
            ps.setString(4, status);
            ps.executeUpdate();
        }
    }

    /** Attendance counts for a day: status to count. */
    public List<String> attendanceFor(Connection c, LocalDate day) throws SQLException {
        List<String> lines = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement("""
                SELECT e.full_name, COALESCE(a.status, 'NOT MARKED')
                  FROM employees e LEFT JOIN attendance a ON a.employee_id = e.id AND a.work_date = ?
                 ORDER BY e.full_name
                """)) {
            ps.setDate(1, Date.valueOf(day));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    lines.add(rs.getString(1) + "|" + rs.getString(2));
                }
            }
        }
        return lines;
    }

    public long insertLeave(Connection c, long employeeId, String type, LocalDate start, LocalDate end, String reason)
            throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO leaves (employee_id, leave_type, start_date, end_date, reason) VALUES (?, ?, ?, ?, ?)",
                Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, employeeId);
            ps.setString(2, type);
            ps.setDate(3, Date.valueOf(start));
            ps.setDate(4, Date.valueOf(end));
            ps.setString(5, reason);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                keys.next();
                return keys.getLong(1);
            }
        }
    }

    public List<LeaveRow> listLeaves(Connection c, String status) throws SQLException {
        String sql = """
                SELECT l.id, e.full_name, l.leave_type, l.start_date, l.end_date, l.status, l.reason
                  FROM leaves l JOIN employees e ON e.id = l.employee_id
                 WHERE (? IS NULL OR l.status = ?)
                 ORDER BY l.start_date DESC
                """;
        List<LeaveRow> rows = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, status);
            ps.setString(2, status);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    rows.add(new LeaveRow(rs.getLong(1), rs.getString(2), rs.getString(3),
                            rs.getDate(4).toLocalDate(), rs.getDate(5).toLocalDate(), rs.getString(6), rs.getString(7)));
                }
            }
        }
        return rows;
    }

    public void decideLeave(Connection c, long leaveId, String status, long decidedBy) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "UPDATE leaves SET status = ?, decided_by = ?, decided_at = NOW() WHERE id = ? AND status = 'PENDING'")) {
            ps.setString(1, status);
            ps.setLong(2, decidedBy);
            ps.setLong(3, leaveId);
            ps.executeUpdate();
        }
    }

    public void insertPerformance(Connection c, long employeeId, LocalDate start, LocalDate end, double score,
                                  String comment, long recordedBy) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("""
                INSERT INTO staff_performance (employee_id, period_start, period_end, score, comment, recorded_by)
                VALUES (?, ?, ?, ?, ?, ?)
                """)) {
            ps.setLong(1, employeeId);
            ps.setDate(2, Date.valueOf(start));
            ps.setDate(3, Date.valueOf(end));
            ps.setBigDecimal(4, java.math.BigDecimal.valueOf(score));
            ps.setString(5, comment);
            ps.setLong(6, recordedBy);
            ps.executeUpdate();
        }
    }
}
```

## src/main/java/com/hotelmanagement/repository/SystemRepository.java

```java
package com.hotelmanagement.repository;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Audit log, hotel settings and notifications. The audit table is append-only (database triggers). */
public final class SystemRepository {

    /** Audit row for the audit screen. */
    public record AuditRow(LocalDateTime at, String user, String action, String entityType, Long entityId, String detail) {
    }

    public void audit(Connection c, Long userId, String username, String action, String entityType,
                      Long entityId, String detail) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("""
                INSERT INTO audit_logs (user_id, username_snapshot, action, entity_type, entity_id, detail)
                VALUES (?, ?, ?, ?, ?, ?)
                """)) {
            ps.setObject(1, userId);
            ps.setString(2, username == null ? "system" : username);
            ps.setString(3, action);
            ps.setString(4, entityType);
            ps.setObject(5, entityId);
            ps.setString(6, detail == null ? null : (detail.length() > 1000 ? detail.substring(0, 1000) : detail));
            ps.executeUpdate();
        }
    }

    public List<AuditRow> recentAudit(Connection c, int limit) throws SQLException {
        List<AuditRow> rows = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement("""
                SELECT created_at, username_snapshot, action, entity_type, entity_id, detail
                  FROM audit_logs ORDER BY created_at DESC, id DESC LIMIT ?
                """)) {
            ps.setInt(1, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    rows.add(new AuditRow(rs.getTimestamp(1).toLocalDateTime(), rs.getString(2), rs.getString(3),
                            rs.getString(4), Database.longOrNull(rs, 5), rs.getString(6)));
                }
            }
        }
        return rows;
    }

    public Map<String, String> settings(Connection c) throws SQLException {
        Map<String, String> map = new LinkedHashMap<>();
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT setting_key, setting_value FROM hotel_settings ORDER BY setting_key");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                map.put(rs.getString(1), rs.getString(2));
            }
        }
        return map;
    }

    public void saveSetting(Connection c, String key, String value, long userId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "UPDATE hotel_settings SET setting_value = ?, updated_by = ? WHERE setting_key = ?")) {
            ps.setString(1, value);
            ps.setLong(2, userId);
            ps.setString(3, key);
            ps.executeUpdate();
        }
    }

    public void notify(Connection c, Long userId, String title, String message) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO notifications (user_id, title, message) VALUES (?, ?, ?)")) {
            ps.setObject(1, userId);
            ps.setString(2, title);
            ps.setString(3, message);
            ps.executeUpdate();
        }
    }

    /** Unread notifications for a user, plus broadcasts (user_id IS NULL). */
    public List<String> unread(Connection c, long userId) throws SQLException {
        List<String> lines = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement("""
                SELECT id, title, message FROM notifications
                 WHERE is_read = 0 AND (user_id = ? OR user_id IS NULL)
                 ORDER BY created_at DESC LIMIT 20
                """)) {
            ps.setLong(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    lines.add(rs.getLong(1) + "|" + rs.getString(2) + "|" + rs.getString(3));
                }
            }
        }
        return lines;
    }

    public void markRead(Connection c, long notificationId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("UPDATE notifications SET is_read = 1 WHERE id = ?")) {
            ps.setLong(1, notificationId);
            ps.executeUpdate();
        }
    }
}
```

## src/main/java/com/hotelmanagement/repository/UserRepository.java

```java
package com.hotelmanagement.repository;

import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.Permission;
import com.hotelmanagement.model.Role;
import com.hotelmanagement.model.user.User;
import com.hotelmanagement.model.user.UserFactory;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;

/** Users, roles and permissions. All SQL is parameterised (NFR-06). */
public final class UserRepository {

    public Optional<User> findByUsername(Connection c, String username) throws SQLException, ValidationException {
        String sql = """
                SELECT u.id, u.username, u.full_name, u.email, u.password_hash, u.active,
                       u.failed_attempts, u.locked_until, u.last_login_at, u.created_at, r.code AS role_code
                  FROM users u JOIN roles r ON r.id = u.role_id
                 WHERE u.username = ?
                """;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, username);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return Optional.empty();
                }
                User user = map(rs);
                user.setPermissions(loadPermissions(c, user.getRole()));
                return Optional.of(user);
            }
        }
    }

    public List<User> findAll(Connection c) throws SQLException, ValidationException {
        List<User> users = new ArrayList<>();
        String sql = """
                SELECT u.id, u.username, u.full_name, u.email, u.password_hash, u.active,
                       u.failed_attempts, u.locked_until, u.last_login_at, u.created_at, r.code AS role_code
                  FROM users u JOIN roles r ON r.id = u.role_id
                 ORDER BY u.username
                """;
        try (PreparedStatement ps = c.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                User user = map(rs);
                user.setPermissions(loadPermissions(c, user.getRole()));
                users.add(user);
            }
        }
        return users;
    }

    /** Inserts a user. The password must already be hashed. Returns the new id. */
    public long insert(Connection c, User user) throws SQLException {
        String sql = """
                INSERT INTO users (username, password_hash, full_name, email, role_id, active)
                VALUES (?, ?, ?, ?, (SELECT id FROM roles WHERE code = ?), ?)
                """;
        try (PreparedStatement ps = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, user.getUsername());
            ps.setString(2, user.getPasswordHash());
            ps.setString(3, user.getFullName());
            ps.setString(4, user.getEmail());
            ps.setString(5, user.getRole().name());
            ps.setBoolean(6, user.isActive());
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                keys.next();
                user.setId(keys.getLong(1));
                return user.getId();
            }
        }
    }

    /** Saves login state after a sign-in attempt: failed count, lock time, last login. */
    public void updateLoginState(Connection c, User user) throws SQLException {
        String sql = "UPDATE users SET failed_attempts = ?, locked_until = ?, last_login_at = ? WHERE id = ?";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, user.getFailedAttempts());
            ps.setTimestamp(2, toTimestamp(user.getLockedUntil()));
            ps.setTimestamp(3, toTimestamp(user.getLastLoginAt()));
            ps.setLong(4, user.getId());
            ps.executeUpdate();
        }
    }

    public void updatePasswordHash(Connection c, long userId, String hash) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("UPDATE users SET password_hash = ? WHERE id = ?")) {
            ps.setString(1, hash);
            ps.setLong(2, userId);
            ps.executeUpdate();
        }
    }

    public void updateProfile(Connection c, User user) throws SQLException {
        String sql = "UPDATE users SET full_name = ?, email = ?, role_id = (SELECT id FROM roles WHERE code = ?), active = ? WHERE id = ?";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, user.getFullName());
            ps.setString(2, user.getEmail());
            ps.setString(3, user.getRole().name());
            ps.setBoolean(4, user.isActive());
            ps.setLong(5, user.getId());
            ps.executeUpdate();
        }
    }

    public void unlock(Connection c, long userId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "UPDATE users SET failed_attempts = 0, locked_until = NULL WHERE id = ?")) {
            ps.setLong(1, userId);
            ps.executeUpdate();
        }
    }

    private EnumSet<Permission> loadPermissions(Connection c, Role role) throws SQLException {
        EnumSet<Permission> set = EnumSet.noneOf(Permission.class);
        String sql = """
                SELECT p.code FROM role_permissions rp
                  JOIN permissions p ON p.id = rp.permission_id
                  JOIN roles r ON r.id = rp.role_id
                 WHERE r.code = ?
                """;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, role.name());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    set.add(Permission.valueOf(rs.getString(1)));
                }
            }
        }
        return set;
    }

    private User map(ResultSet rs) throws SQLException, ValidationException {
        Role role = Role.fromCode(rs.getString("role_code"));
        User user = UserFactory.create(role, rs.getString("username"), rs.getString("full_name"));
        user.setId(rs.getLong("id"));
        user.setEmail(rs.getString("email"));
        user.restorePasswordHash(rs.getString("password_hash"));
        user.setActive(rs.getBoolean("active"));
        user.setFailedAttempts(rs.getInt("failed_attempts"));
        user.setLockedUntil(toLocal(rs.getTimestamp("locked_until")));
        user.setLastLoginAt(toLocal(rs.getTimestamp("last_login_at")));
        user.setCreatedAt(toLocal(rs.getTimestamp("created_at")));
        return user;
    }

    static Timestamp toTimestamp(LocalDateTime t) {
        return t == null ? null : Timestamp.valueOf(t);
    }

    static LocalDateTime toLocal(Timestamp t) {
        return t == null ? null : t.toLocalDateTime();
    }
}
```

## src/main/java/com/hotelmanagement/security/AuthorizationService.java

```java
package com.hotelmanagement.security;

import com.hotelmanagement.exception.AuthorizationException;
import com.hotelmanagement.model.Permission;

/**
 * Permission checks used by services. The UI hides controls for convenience, but
 * every service method calls require(...) first, so the rule holds even if a screen is wrong.
 */
public final class AuthorizationService {

    public void require(Permission permission) throws AuthorizationException {
        Session session = SessionContext.current()
                .orElseThrow(() -> new AuthorizationException("Please sign in first"));
        if (!session.getUser().hasPermission(permission)) {
            throw new AuthorizationException("Your role does not allow this action (" + permission.name() + ")");
        }
    }

    public boolean can(Permission permission) {
        return SessionContext.current()
                .map(s -> s.getUser().hasPermission(permission))
                .orElse(false);
    }
}
```

## src/main/java/com/hotelmanagement/security/DemoAccountSeeder.java

```java
package com.hotelmanagement.security;

import com.hotelmanagement.exception.HotelException;
import com.hotelmanagement.repository.Database;
import com.hotelmanagement.repository.UserRepository;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Replaces the placeholder hashes that 03_sample_data.sql inserts (NEEDS_HASH) with
 * BCrypt hashes of the demo passwords listed in database/README.md. Runs at start-up.
 * Demo accounts only. Real deployments should disable this and set passwords by hand.
 */
public final class DemoAccountSeeder {

    static final Map<String, String> DEMO_PASSWORDS = new LinkedHashMap<>();

    static {
        DEMO_PASSWORDS.put("admin", "Admin@123");
        DEMO_PASSWORDS.put("manager", "Manager@123");
        DEMO_PASSWORDS.put("reception", "Reception@123");
        DEMO_PASSWORDS.put("accounts", "Accounts@123");
        DEMO_PASSWORDS.put("housekeeping", "Housekeeping@123");
        DEMO_PASSWORDS.put("restaurant", "Restaurant@123");
    }

    private final PasswordHasher hasher;

    public DemoAccountSeeder(PasswordHasher hasher) {
        this.hasher = hasher;
    }

    /** Returns the number of accounts that were given a real hash. */
    public int seedIfNeeded() throws HotelException {
        return Database.transact(c -> {
            int updated = 0;
            UserRepository users = new UserRepository();
            for (Map.Entry<String, String> entry : DEMO_PASSWORDS.entrySet()) {
                var found = users.findByUsername(c, entry.getKey());
                if (found.isPresent() && "NEEDS_HASH".equals(found.get().getPasswordHash())) {
                    users.updatePasswordHash(c, found.get().getId(), hasher.hash(entry.getValue()));
                    updated++;
                }
            }
            return updated;
        });
    }
}
```

## src/main/java/com/hotelmanagement/security/PasswordHasher.java

```java
package com.hotelmanagement.security;

import com.hotelmanagement.exception.ValidationException;
import org.mindrot.jbcrypt.BCrypt;

/** BCrypt hashing (cost 12, NFR-06). Plain-text passwords are never stored or logged. */
public final class PasswordHasher {

    private static final int COST = 12;

    public String hash(String plainText) throws ValidationException {
        PasswordPolicy.check(plainText);
        return BCrypt.hashpw(plainText, BCrypt.gensalt(COST));
    }

    public boolean matches(String plainText, String storedHash) {
        if (plainText == null || storedHash == null || !storedHash.startsWith("$2")) {
            return false;
        }
        return BCrypt.checkpw(plainText, storedHash);
    }
}
```

## src/main/java/com/hotelmanagement/security/PasswordPolicy.java

```java
package com.hotelmanagement.security;

import com.hotelmanagement.exception.ValidationException;

/** Minimum password rules. Kept simple enough for front-desk staff to use daily. */
public final class PasswordPolicy {

    private PasswordPolicy() {
    }

    public static void check(String password) throws ValidationException {
        if (password == null || password.length() < 8) {
            throw new ValidationException("Password must be at least 8 characters");
        }
        if (password.length() > 72) {
            throw new ValidationException("Password must be 72 characters or fewer");
        }
        if (!password.matches(".*[A-Za-z].*") || !password.matches(".*\\d.*")) {
            throw new ValidationException("Password must contain at least one letter and one digit");
        }
    }
}
```

## src/main/java/com/hotelmanagement/security/Session.java

```java
package com.hotelmanagement.security;

import com.hotelmanagement.model.user.User;

import java.time.Duration;
import java.time.LocalDateTime;

/**
 * The signed-in user and their activity clock. Expires after the idle timeout
 * (default 30 minutes, FR-01). Every user action calls touch().
 */
public final class Session {

    private final User user;
    private final LocalDateTime startedAt;
    private LocalDateTime lastActivity;

    public Session(User user, LocalDateTime now) {
        this.user = user;
        this.startedAt = now;
        this.lastActivity = now;
    }

    public User getUser() {
        return user;
    }

    public LocalDateTime getStartedAt() {
        return startedAt;
    }

    public void touch(LocalDateTime now) {
        this.lastActivity = now;
    }

    public boolean isExpired(LocalDateTime now, int idleMinutes) {
        return Duration.between(lastActivity, now).toMinutes() >= idleMinutes;
    }
}
```

## src/main/java/com/hotelmanagement/security/SessionContext.java

```java
package com.hotelmanagement.security;

import java.util.Optional;

/**
 * Holds the one active session for this desktop app. Thread-safe, because
 * background tasks read the current user to write audit entries.
 */
public final class SessionContext {

    private static volatile Session current;

    private SessionContext() {
    }

    public static void start(Session session) {
        current = session;
    }

    public static void end() {
        current = null;
    }

    public static Optional<Session> current() {
        return Optional.ofNullable(current);
    }

    public static Session require() {
        Session s = current;
        if (s == null) {
            throw new IllegalStateException("No user is signed in");
        }
        return s;
    }
}
```

## src/main/java/com/hotelmanagement/service/AppServices.java

```java
package com.hotelmanagement.service;

import com.hotelmanagement.security.AuthorizationService;
import com.hotelmanagement.security.PasswordHasher;

/**
 * Creates each service once and shares it with the screens. This is manual wiring through
 * constructors (ADR-0003), not a framework, so the dependencies are visible in the code.
 */
public final class AppServices {

    private static volatile AppServices instance;

    public final PasswordHasher hasher = new PasswordHasher();
    public final AuthorizationService auth = new AuthorizationService();
    public final AuditService audit = new AuditService();
    public final AuthService authService = new AuthService(hasher);
    public final RoomService rooms = new RoomService(auth, audit);
    public final GuestService guests = new GuestService(auth, audit);
    public final ReservationService reservations = new ReservationService(auth, audit);
    public final FrontDeskService frontDesk = new FrontDeskService(auth, audit);
    public final BillingService billing = new BillingService(auth, audit);
    public final RestaurantService restaurant = new RestaurantService(auth, audit);
    public final HousekeepingService housekeeping = new HousekeepingService(auth, audit);
    public final StaffService staff = new StaffService(auth, audit);
    public final InventoryService inventory = new InventoryService(auth, audit);
    public final UserAdminService users = new UserAdminService(hasher, auth, audit);
    public final SettingsService settings = new SettingsService(auth, audit);
    public final ReportService reports = new ReportService(auth, audit);
    public final RoleAdminService roleAdmin = new RoleAdminService(auth, audit);

    private AppServices() {
    }

    public static AppServices get() {
        if (instance == null) {
            synchronized (AppServices.class) {
                if (instance == null) {
                    instance = new AppServices();
                }
            }
        }
        return instance;
    }
}
```

## src/main/java/com/hotelmanagement/service/AuditService.java

```java
package com.hotelmanagement.service;

import com.hotelmanagement.exception.AuthorizationException;
import com.hotelmanagement.exception.HotelException;
import com.hotelmanagement.model.Permission;
import com.hotelmanagement.repository.Database;
import com.hotelmanagement.repository.SystemRepository;
import com.hotelmanagement.security.AuthorizationService;
import com.hotelmanagement.security.Session;
import com.hotelmanagement.security.SessionContext;

import java.sql.Connection;
import java.sql.SQLException;
import java.util.List;

/** Writes audit entries inside the caller's transaction and reads the log for the audit screen (FR-13). */
public final class AuditService {

    private final SystemRepository repo = new SystemRepository();
    private final AuthorizationService auth = new AuthorizationService();

    /** Records an action by the signed-in user. Called inside a service transaction. */
    public void record(Connection c, String action, String entityType, Long entityId, String detail)
            throws SQLException {
        Session session = SessionContext.current().orElse(null);
        Long userId = session == null ? null : session.getUser().getId();
        String username = session == null ? "system" : session.getUser().getUsername();
        repo.audit(c, userId, username, action, entityType, entityId, detail);
    }

    public List<SystemRepository.AuditRow> recent(int limit) throws HotelException {
        auth.require(Permission.AUDIT_VIEW);
        return Database.read(c -> repo.recentAudit(c, limit));
    }

    /** Used by services that run without a session (login, scheduled jobs). */
    public void recordSystem(Connection c, String action, String detail) throws SQLException {
        repo.audit(c, null, "system", action, null, null, detail);
    }

    static void requireAuditView(AuthorizationService auth) throws AuthorizationException {
        auth.require(Permission.AUDIT_VIEW);
    }
}
```

## src/main/java/com/hotelmanagement/service/AuthService.java

```java
package com.hotelmanagement.service;

import com.hotelmanagement.exception.AuthenticationException;
import com.hotelmanagement.exception.HotelException;
import com.hotelmanagement.model.user.User;
import com.hotelmanagement.repository.Database;
import com.hotelmanagement.repository.SystemRepository;
import com.hotelmanagement.repository.UserRepository;
import com.hotelmanagement.security.PasswordHasher;
import com.hotelmanagement.security.Session;
import com.hotelmanagement.security.SessionContext;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * Sign-in with lockout (FR-01). The failed-attempt count is committed even when the login
 * is refused, so the lockout survives the exception. That is why the decision is made inside
 * the transaction and the exception is thrown after it commits.
 */
public final class AuthService {

    private final UserRepository users = new UserRepository();
    private final SystemRepository system = new SystemRepository();
    private final PasswordHasher hasher;

    public AuthService(PasswordHasher hasher) {
        this.hasher = hasher;
    }

    private record Outcome(User user, String refusal) {
    }

    public Session login(String username, String password) throws HotelException {
        if (username == null || username.isBlank() || password == null || password.isEmpty()) {
            throw new AuthenticationException("Enter your username and password");
        }
        String name = username.trim();

        Outcome outcome = Database.transact(c -> {
            Map<String, String> settings = system.settings(c);
            int maxAttempts = Integer.parseInt(settings.getOrDefault("auth.max_failed_logins", "5"));
            int lockMinutes = Integer.parseInt(settings.getOrDefault("auth.lock_minutes", "15"));
            LocalDateTime now = LocalDateTime.now();

            var found = users.findByUsername(c, name);
            if (found.isEmpty()) {
                system.audit(c, null, name, "LOGIN_FAILED", "USER", null, "Unknown username");
                return new Outcome(null, "Invalid username or password");
            }
            User user = found.get();
            if (!user.isActive()) {
                system.audit(c, user.getId(), user.getUsername(), "LOGIN_REFUSED", "USER", user.getId(), "Inactive account");
                return new Outcome(null, "This account is inactive. Ask the administrator.");
            }
            if (user.isLocked(now)) {
                system.audit(c, user.getId(), user.getUsername(), "LOGIN_REFUSED", "USER", user.getId(), "Locked");
                return new Outcome(null, "Account is locked until " + user.getLockedUntil().toLocalTime().withNano(0)
                        + ". Ask the administrator to unlock it.");
            }
            if (!hasher.matches(password, user.getPasswordHash())) {
                user.recordFailedAttempt(maxAttempts, lockMinutes, now);
                users.updateLoginState(c, user);
                system.audit(c, user.getId(), user.getUsername(), "LOGIN_FAILED", "USER", user.getId(),
                        "Wrong password, failed attempts " + user.getFailedAttempts());
                return new Outcome(null, "Invalid username or password");
            }
            user.recordSuccessfulLogin(now);
            users.updateLoginState(c, user);
            system.audit(c, user.getId(), user.getUsername(), "LOGIN_SUCCESS", "USER", user.getId(), "Signed in");
            return new Outcome(user, null);
        });

        if (outcome.refusal() != null) {
            throw new AuthenticationException(outcome.refusal());
        }
        Session session = new Session(outcome.user(), LocalDateTime.now());
        SessionContext.start(session);
        return session;
    }

    /** Ends the session and writes the audit entry. */
    public void logout() {
        SessionContext.current().ifPresent(s -> {
            try {
                Database.transact(c -> {
                    system.audit(c, s.getUser().getId(), s.getUser().getUsername(), "LOGOUT", "USER",
                            s.getUser().getId(), "Signed out");
                    return null;
                });
            } catch (HotelException ignored) {
                // Logging out must succeed even if the database is unreachable.
            }
        });
        SessionContext.end();
    }

    /** True when the idle timeout has passed. The UI calls logout() and returns to the login screen. */
    public boolean isSessionExpired(int idleMinutes) {
        return SessionContext.current()
                .map(s -> s.isExpired(LocalDateTime.now(), idleMinutes))
                .orElse(true);
    }

    public void touch() {
        SessionContext.current().ifPresent(s -> s.touch(LocalDateTime.now()));
    }
}
```

## src/main/java/com/hotelmanagement/service/BillingService.java

```java
package com.hotelmanagement.service;

import com.hotelmanagement.exception.HotelException;
import com.hotelmanagement.exception.PaymentFailedException;
import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.Permission;
import com.hotelmanagement.model.billing.Invoice;
import com.hotelmanagement.model.billing.InvoiceItem;
import com.hotelmanagement.model.billing.InvoiceStatus;
import com.hotelmanagement.model.billing.Payment;
import com.hotelmanagement.model.billing.PaymentFactory;
import com.hotelmanagement.model.billing.PaymentMethod;
import com.hotelmanagement.model.billing.Refund;
import com.hotelmanagement.model.value.Money;
import com.hotelmanagement.repository.BillingRepository;
import com.hotelmanagement.repository.BillingRepository.InvoiceSummary;
import com.hotelmanagement.repository.BillingRepository.PaymentRow;
import com.hotelmanagement.repository.Database;
import com.hotelmanagement.security.AuthorizationService;
import com.hotelmanagement.security.SessionContext;

import java.math.BigDecimal;
import java.util.List;

/** Invoices, payments and refunds (FR-07). Money rules are enforced by the model; storage is in one transaction. */
public final class BillingService {

    /** Invoice plus its payment history and the payments that can still be refunded. */
    public record InvoiceDetail(Invoice invoice, List<PaymentRow> payments, List<PaymentRow> refundable) {
    }

    private final BillingRepository billing = new BillingRepository();
    private final AuthorizationService auth;
    private final AuditService audit;

    public BillingService(AuthorizationService auth, AuditService audit) {
        this.auth = auth;
        this.audit = audit;
    }

    public List<InvoiceSummary> list(InvoiceStatus status, String text) throws HotelException {
        auth.require(Permission.INVOICE_VIEW);
        return Database.read(c -> billing.list(c, status, text));
    }

    public InvoiceDetail detail(long invoiceId) throws HotelException {
        auth.require(Permission.INVOICE_VIEW);
        return Database.read(c -> {
            Invoice inv = billing.findById(c, invoiceId)
                    .orElseThrow(() -> new ValidationException("Invoice not found"));
            return new InvoiceDetail(inv, billing.paymentsFor(c, invoiceId), billing.refundablePayments(c, invoiceId));
        });
    }

    /** Adds a service charge (laundry, minibar, extra bed) to an unpaid invoice. */
    public Invoice addCharge(long invoiceId, String description, int quantity, BigDecimal unitPrice)
            throws HotelException {
        auth.require(Permission.INVOICE_MANAGE);
        return Database.transact(c -> {
            Invoice inv = billing.findById(c, invoiceId).orElseThrow(() -> new ValidationException("Invoice not found"));
            InvoiceItem item = new InvoiceItem(InvoiceItem.Type.SERVICE, description, quantity,
                    Money.of(unitPrice), null, null);
            inv.addItem(item);
            billing.insertItem(c, invoiceId, item);
            billing.saveTotals(c, inv);
            audit.record(c, "CHARGE_ADDED", "INVOICE", invoiceId, description + " " + item.lineTotal());
            return inv;
        });
    }

    /** Records a payment. The amount cannot exceed the balance due (Invoice.applyPayment). */
    public Invoice recordPayment(long invoiceId, PaymentMethod method, BigDecimal amount, String reference)
            throws HotelException {
        auth.require(Permission.PAYMENT_MANAGE);
        long userId = SessionContext.require().getUser().getId();
        return Database.transact(c -> {
            Invoice inv = billing.findById(c, invoiceId).orElseThrow(() -> new ValidationException("Invoice not found"));
            Payment payment = PaymentFactory.create(method, invoiceId, Money.of(amount), reference);
            payment.process();
            inv.applyPayment(payment.getAmount());
            billing.insertPayment(c, payment, userId);
            billing.saveTotals(c, inv);
            audit.record(c, "PAYMENT_RECORDED", "INVOICE", invoiceId, payment.describe());
            return inv;
        });
    }

    /** Refunds part or all of one payment. A reason is required. The refund cannot exceed what is left on that payment. */
    public Invoice refund(long invoiceId, long paymentId, BigDecimal amount, String reason) throws HotelException {
        auth.require(Permission.REFUND_MANAGE);
        long userId = SessionContext.require().getUser().getId();
        return Database.transact(c -> {
            Invoice inv = billing.findById(c, invoiceId).orElseThrow(() -> new ValidationException("Invoice not found"));
            Money requested = Money.of(amount);
            PaymentRow source = billing.refundablePayments(c, invoiceId).stream()
                    .filter(p -> p.id() == paymentId).findFirst()
                    .orElseThrow(() -> new PaymentFailedException("This payment cannot be refunded"));
            if (requested.compareTo(source.amount()) > 0) {
                throw new PaymentFailedException("Refund is more than the refundable amount on this payment ("
                        + source.amount().format() + ")");
            }
            Refund refund = new Refund(paymentId, invoiceId, requested, reason);
            inv.applyRefund(requested);
            billing.insertRefund(c, paymentId, invoiceId, refund, userId);
            billing.saveTotals(c, inv);
            audit.record(c, "REFUND", "INVOICE", invoiceId, requested + " refunded: " + refund.getReason());
            return inv;
        });
    }

    /** Refunds need the payment list, so the screen calls this to show what can be refunded. */
    public List<PaymentRow> refundable(long invoiceId) throws HotelException {
        auth.require(Permission.REFUND_MANAGE);
        return Database.read(c -> billing.refundablePayments(c, invoiceId));
    }

    static boolean isSettled(Invoice inv) {
        return inv.getStatus() == InvoiceStatus.PAID;
    }
}
```

## src/main/java/com/hotelmanagement/service/FrontDeskService.java

```java
package com.hotelmanagement.service;

import com.hotelmanagement.exception.HotelException;
import com.hotelmanagement.exception.InvalidReservationException;
import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.Permission;
import com.hotelmanagement.model.billing.Invoice;
import com.hotelmanagement.model.billing.InvoiceItem;
import com.hotelmanagement.model.operations.HousekeepingTask;
import com.hotelmanagement.model.operations.Reservation;
import com.hotelmanagement.model.operations.ReservationStatus;
import com.hotelmanagement.model.room.Room;
import com.hotelmanagement.model.room.RoomStatus;
import com.hotelmanagement.repository.BillingRepository;
import com.hotelmanagement.repository.Database;
import com.hotelmanagement.repository.GuestRepository;
import com.hotelmanagement.repository.HousekeepingRepository;
import com.hotelmanagement.repository.ReservationRepository;
import com.hotelmanagement.repository.RoomRepository;
import com.hotelmanagement.repository.SystemRepository;
import com.hotelmanagement.security.AuthorizationService;
import com.hotelmanagement.security.SessionContext;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Check-in and check-out (FR-06). Each operation is one transaction, so a failed check-out
 * never leaves a room cleaned but unbilled, or billed but still occupied.
 */
public final class FrontDeskService {

    private final ReservationRepository reservations = new ReservationRepository();
    private final RoomRepository rooms = new RoomRepository();
    private final GuestRepository guests = new GuestRepository();
    private final BillingRepository billing = new BillingRepository();
    private final HousekeepingRepository housekeeping = new HousekeepingRepository();
    private final SystemRepository system = new SystemRepository();
    private final AuthorizationService auth;
    private final AuditService audit;

    public FrontDeskService(AuthorizationService auth, AuditService audit) {
        this.auth = auth;
        this.audit = audit;
    }

    /** Verifies the reservation and guest ID, assigns occupied status to the rooms, records the time. */
    public void checkIn(long reservationId) throws HotelException {
        auth.require(Permission.CHECKIN_CHECKOUT);
        long userId = SessionContext.require().getUser().getId();
        Database.transact(c -> {
            Reservation r = reservations.findById(c, reservationId)
                    .orElseThrow(() -> new ValidationException("Reservation not found"));
            if (r.getStatus() != ReservationStatus.CONFIRMED) {
                throw new InvalidReservationException("Only a confirmed reservation can be checked in (status is "
                        + r.getStatus() + ")");
            }
            if (r.getStay().getStart().isAfter(LocalDate.now())) {
                throw new InvalidReservationException("Check-in is allowed from " + r.getStay().getStart());
            }
            var guest = guests.findById(c, r.getGuestId()).orElseThrow();
            if (!guest.hasVerifiedIdentity()) {
                throw new ValidationException("Record the guest's passport or NID before check-in");
            }
            r.moveTo(ReservationStatus.CHECKED_IN);
            for (Reservation.RoomLine line : r.getRooms()) {
                Room room = rooms.findById(c, line.roomId()).orElseThrow();
                room.changeStatus(RoomStatus.OCCUPIED);
                rooms.updateStatus(c, line.roomId(), RoomStatus.OCCUPIED);
            }
            reservations.updateStatus(c, reservationId, ReservationStatus.CHECKED_IN, null);
            reservations.recordCheckIn(c, reservationId, userId);
            audit.record(c, "CHECK_IN", "RESERVATION", reservationId, r.getConfirmationNumber());
            return null;
        });
    }

    /**
     * Builds the final bill (room nights, discount, restaurant charges, tax), records the
     * check-out, moves the rooms to CLEANING and creates a cleaning task for each room.
     * Returns the invoice, which may still have a balance for the caller to collect.
     */
    public Invoice checkOut(long reservationId) throws HotelException {
        auth.require(Permission.CHECKIN_CHECKOUT);
        long userId = SessionContext.require().getUser().getId();
        return Database.transact(c -> {
            Reservation r = reservations.findById(c, reservationId)
                    .orElseThrow(() -> new ValidationException("Reservation not found"));
            r.moveTo(ReservationStatus.CHECKED_OUT);       // only CHECKED_IN may check out

            BigDecimal taxRate = SettingsService.taxRate(system.settings(c));
            var existingId = billing.findOpenInvoiceForRoomStay(c, reservationId);
            Invoice inv;
            boolean isNew;
            if (existingId.isPresent()) {
                inv = billing.findById(c, existingId.get()).orElseThrow();
                isNew = false;
            } else {
                inv = new Invoice("TMP", reservationId, r.getGuestId(), taxRate);
                billing.insertInvoice(c, inv, userId);
                isNew = true;
            }

            List<InvoiceItem> added = new java.util.ArrayList<>();
            boolean hasRoomCharges = inv.getItems().stream().anyMatch(i -> i.getType() == InvoiceItem.Type.ROOM);
            if (!hasRoomCharges) {
                long nights = r.getStay().nights();
                for (Reservation.RoomLine line : r.getRooms()) {
                    InvoiceItem item = new InvoiceItem(InvoiceItem.Type.ROOM,
                            "Room " + line.roomNumber() + ", " + nights + " night(s)",
                            (int) nights, line.nightlyRate(), line.roomId(), null);
                    inv.addItem(item);
                    added.add(item);
                }
            }
            inv.setDiscount(r.discountFor(r.roomCharge()));
            for (InvoiceItem item : added) {
                billing.insertItem(c, inv.getId(), item);
            }
            billing.saveTotals(c, inv);

            // Rooms: occupied to cleaning, and one cleaning task per room (Phase 1, section 8.1).
            for (Reservation.RoomLine line : r.getRooms()) {
                Room room = rooms.findById(c, line.roomId()).orElseThrow();
                room.changeStatus(RoomStatus.CLEANING);
                rooms.updateStatus(c, line.roomId(), RoomStatus.CLEANING);
                housekeeping.insertTask(c, line.roomId(), HousekeepingTask.Type.CLEANING, LocalDate.now(),
                        null, "Post check-out clean", userId);
            }

            reservations.updateStatus(c, reservationId, ReservationStatus.CHECKED_OUT, null);
            reservations.recordCheckOut(c, reservationId, inv.getId(), userId);
            audit.record(c, "CHECK_OUT", "INVOICE", inv.getId(),
                    r.getConfirmationNumber() + (isNew ? " new invoice" : " existing invoice") + ", balance " + inv.balanceDue());
            return billing.findById(c, inv.getId()).orElseThrow();
        });
    }
}
```

## src/main/java/com/hotelmanagement/service/GuestService.java

```java
package com.hotelmanagement.service;

import com.hotelmanagement.exception.HotelException;
import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.Permission;
import com.hotelmanagement.model.operations.Guest;
import com.hotelmanagement.repository.Database;
import com.hotelmanagement.repository.GuestRepository;
import com.hotelmanagement.security.AuthorizationService;

import java.util.List;
import java.util.Optional;

/** Guest registration, profile editing and search (FR-04). */
public final class GuestService {

    private final GuestRepository guests = new GuestRepository();
    private final AuthorizationService auth;
    private final AuditService audit;

    public GuestService(AuthorizationService auth, AuditService audit) {
        this.auth = auth;
        this.audit = audit;
    }

    public List<Guest> search(String text) throws HotelException {
        auth.require(Permission.GUEST_VIEW);
        return Database.read(c -> guests.search(c, text));
    }

    public Optional<Guest> find(long id) throws HotelException {
        auth.require(Permission.GUEST_VIEW);
        return Database.read(c -> guests.findById(c, id));
    }

    public Guest register(String fullName, String phone, String email, String address, String nationality,
                          Guest.IdType idType, String idNumber) throws HotelException {
        auth.require(Permission.GUEST_MANAGE);
        Guest g = new Guest(fullName, phone);
        g.setEmail(email);
        g.setAddress(address);
        g.setNationality(nationality);
        g.setIdentity(idType, idNumber);
        return Database.transact(c -> {
            guests.insert(c, g);
            audit.record(c, "GUEST_REGISTERED", "GUEST", g.getId(), g.getFullName());
            return g;
        });
    }

    public void update(Guest g) throws HotelException {
        auth.require(Permission.GUEST_MANAGE);
        Database.transact(c -> {
            guests.update(c, g);
            audit.record(c, "GUEST_UPDATED", "GUEST", g.getId(), g.getFullName());
            return null;
        });
    }

    /** A guest's stays and unpaid balance (FR-04: guest history and outstanding balances). */
    public record History(List<com.hotelmanagement.model.operations.Reservation> stays,
                          com.hotelmanagement.model.value.Money outstanding) {
    }

    public History history(long guestId) throws HotelException {
        auth.require(Permission.GUEST_VIEW);
        return Database.read(c -> new History(
                new com.hotelmanagement.repository.ReservationRepository().findByGuest(c, guestId),
                guests.outstandingBalance(c, guestId)));
    }

    /** Refuses deletion-like actions while the guest owes money (Phase 1, FR-04). */
    public void requireNoOpenBalance(long guestId) throws HotelException {
        boolean owing = Database.read(c -> guests.hasOpenBalance(c, guestId));
        if (owing) {
            throw new ValidationException("This guest has an unpaid balance. Settle it before this change.");
        }
    }
}
```

## src/main/java/com/hotelmanagement/service/HousekeepingService.java

```java
package com.hotelmanagement.service;

import com.hotelmanagement.exception.AuthorizationException;
import com.hotelmanagement.exception.HotelException;
import com.hotelmanagement.exception.InvalidReservationException;
import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.Permission;
import com.hotelmanagement.model.operations.HousekeepingTask;
import com.hotelmanagement.model.operations.MaintenanceRequest;
import com.hotelmanagement.model.room.Room;
import com.hotelmanagement.model.room.RoomStatus;
import com.hotelmanagement.repository.Database;
import com.hotelmanagement.repository.HousekeepingRepository;
import com.hotelmanagement.repository.RoomRepository;
import com.hotelmanagement.repository.SystemRepository;
import com.hotelmanagement.security.AuthorizationService;
import com.hotelmanagement.security.SessionContext;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * Cleaning tasks, room readiness and maintenance requests (FR-08).
 * Housekeeping staff see only their own tasks, enforced here, not just on screen.
 */
public final class HousekeepingService {

    private final HousekeepingRepository hk = new HousekeepingRepository();
    private final RoomRepository rooms = new RoomRepository();
    private final SystemRepository system = new SystemRepository();
    private final AuthorizationService auth;
    private final AuditService audit;

    public HousekeepingService(AuthorizationService auth, AuditService audit) {
        this.auth = auth;
        this.audit = audit;
    }

    /** Tasks for the screen. Housekeeping staff without the manage permission see only their own. */
    public List<HousekeepingRepository.TaskRow> tasks(String status) throws HotelException {
        auth.require(Permission.HOUSEKEEPING_OWN);
        boolean manager = auth.can(Permission.HOUSEKEEPING_MANAGE);
        long userId = SessionContext.require().getUser().getId();
        return Database.read(c -> {
            Long employeeId = null;
            if (!manager) {
                employeeId = hk.employeeIdForUser(c, userId).orElse(-1L);
            }
            return hk.listTasks(c, status, employeeId);
        });
    }

    public long createTask(long roomId, HousekeepingTask.Type type, LocalDate date, Long employeeId, String notes)
            throws HotelException {
        auth.require(Permission.HOUSEKEEPING_MANAGE);
        long userId = SessionContext.require().getUser().getId();
        return Database.transact(c -> {
            long id = hk.insertTask(c, roomId, type, date, employeeId, notes, userId);
            audit.record(c, "TASK_CREATED", "HOUSEKEEPING_TASK", id, type + " for room " + roomId);
            return id;
        });
    }

    /** Assigns an open task to a staff member. Only managers can assign. */
    public void assign(long taskId, long employeeId) throws HotelException {
        auth.require(Permission.HOUSEKEEPING_MANAGE);
        Database.transact(c -> {
            HousekeepingTask task = hk.findTask(c, taskId).orElseThrow(() -> new ValidationException("Task not found"));
            task.assignTo(employeeId);
            hk.saveTask(c, task, null, null);
            audit.record(c, "TASK_ASSIGNED", "HOUSEKEEPING_TASK", taskId, "employee " + employeeId);
            return null;
        });
    }

    public void start(long taskId) throws HotelException {
        auth.require(Permission.HOUSEKEEPING_OWN);
        long userId = SessionContext.require().getUser().getId();
        Database.transact(c -> {
            HousekeepingTask task = loadOwnedTask(c, taskId, userId);
            LocalDateTime now = LocalDateTime.now();
            task.start(now);
            hk.saveTask(c, task, now, null);
            audit.record(c, "TASK_STARTED", "HOUSEKEEPING_TASK", taskId, null);
            return null;
        });
    }

    /** Completes a cleaning task. The room becomes AVAILABLE unless it has a serious open fault. */
    public void complete(long taskId) throws HotelException {
        auth.require(Permission.HOUSEKEEPING_OWN);
        long userId = SessionContext.require().getUser().getId();
        Database.transact(c -> {
            HousekeepingTask task = loadOwnedTask(c, taskId, userId);
            LocalDateTime now = LocalDateTime.now();
            task.complete(now);
            hk.saveTask(c, task, task.getStartedAt(), now);
            if (task.getType() == HousekeepingTask.Type.CLEANING) {
                Room room = rooms.findById(c, task.getRoomId()).orElseThrow();
                if (room.getStatus() == RoomStatus.CLEANING) {
                    RoomStatus next = hk.hasOpenSeriousFault(c, room.getId()) ? RoomStatus.MAINTENANCE : RoomStatus.AVAILABLE;
                    room.changeStatus(next);
                    rooms.updateStatus(c, room.getId(), next);
                }
            }
            audit.record(c, "TASK_DONE", "HOUSEKEEPING_TASK", taskId, null);
            return null;
        });
    }

    /** Reports a fault. URGENT takes the room out of service immediately. */
    public long reportMaintenance(long roomId, MaintenanceRequest.Priority priority, String description)
            throws HotelException {
        auth.require(Permission.MAINTENANCE_REPORT);
        long userId = SessionContext.require().getUser().getId();
        return Database.transact(c -> {
            MaintenanceRequest request = new MaintenanceRequest(roomId, priority, description);
            long id = hk.insertMaintenance(c, roomId, request, userId);
            if (priority == MaintenanceRequest.Priority.URGENT) {
                Room room = rooms.findById(c, roomId).orElseThrow();
                if (room.getStatus() != RoomStatus.MAINTENANCE) {
                    room.changeStatus(RoomStatus.MAINTENANCE);
                    rooms.updateStatus(c, roomId, RoomStatus.MAINTENANCE);
                }
            }
            system.notify(c, null, "Maintenance " + priority, "Room " + roomId + ": " + description);
            audit.record(c, "MAINTENANCE_REPORTED", "ROOM", roomId, priority + " " + description);
            return id;
        });
    }

    public List<HousekeepingRepository.MaintenanceRow> maintenance(boolean openOnly) throws HotelException {
        auth.require(Permission.MAINTENANCE_REPORT);
        return Database.read(c -> hk.listMaintenance(c, openOnly));
    }

    /** Resolves a fault. The room moves to CLEANING for a final clean and check before it is sold again. */
    public void resolveMaintenance(long requestId) throws HotelException {
        auth.require(Permission.MAINTENANCE_MANAGE);
        Database.transact(c -> {
            long roomId = hk.roomIdForMaintenance(c, requestId).orElseThrow(() -> new ValidationException("Request not found"));
            hk.updateMaintenanceStatus(c, requestId, "RESOLVED");
            if (!hk.hasOpenSeriousFault(c, roomId)) {
                Room room = rooms.findById(c, roomId).orElseThrow();
                if (room.getStatus() == RoomStatus.MAINTENANCE) {
                    room.changeStatus(RoomStatus.CLEANING);
                    rooms.updateStatus(c, roomId, RoomStatus.CLEANING);
                    hk.insertTask(c, roomId, HousekeepingTask.Type.INSPECTION, LocalDate.now(), null,
                            "Inspection after repair", SessionContext.require().getUser().getId());
                }
            }
            audit.record(c, "MAINTENANCE_RESOLVED", "ROOM", roomId, "request " + requestId);
            return null;
        });
    }

    private HousekeepingTask loadOwnedTask(java.sql.Connection c, long taskId, long userId) throws Exception {
        HousekeepingTask task = hk.findTask(c, taskId).orElseThrow(() -> new ValidationException("Task not found"));
        boolean manager = auth.can(Permission.HOUSEKEEPING_MANAGE);
        if (!manager) {
            Optional<Long> myEmployee = hk.employeeIdForUser(c, userId);
            if (myEmployee.isEmpty() || !myEmployee.get().equals(task.getAssignedEmployeeId())) {
                throw new AuthorizationException("This task is not assigned to you");
            }
        }
        if (task.getStatus() == HousekeepingTask.Status.CANCELLED) {
            throw new InvalidReservationException("This task was cancelled");
        }
        return task;
    }
}
```

## src/main/java/com/hotelmanagement/service/InventoryService.java

```java
package com.hotelmanagement.service;

import com.hotelmanagement.exception.HotelException;
import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.Permission;
import com.hotelmanagement.model.operations.InventoryItem;
import com.hotelmanagement.model.value.Money;
import com.hotelmanagement.repository.Database;
import com.hotelmanagement.repository.InventoryRepository;
import com.hotelmanagement.security.AuthorizationService;
import com.hotelmanagement.security.SessionContext;

import java.math.BigDecimal;
import java.util.List;

/** Stock items, suppliers, stock-in and stock-out (FR-11). Quantity can never go negative. */
public final class InventoryService {

    private final InventoryRepository inventory = new InventoryRepository();
    private final AuthorizationService auth;
    private final AuditService audit;

    public InventoryService(AuthorizationService auth, AuditService audit) {
        this.auth = auth;
        this.audit = audit;
    }

    public List<InventoryRepository.ItemRow> items(boolean lowStockOnly) throws HotelException {
        auth.require(Permission.INVENTORY_MANAGE);
        return Database.read(c -> inventory.listItems(c, lowStockOnly));
    }

    public List<String> categories() throws HotelException {
        auth.require(Permission.INVENTORY_MANAGE);
        return Database.read(inventory::categoryNames);
    }

    public List<String> suppliers() throws HotelException {
        auth.require(Permission.INVENTORY_MANAGE);
        return Database.read(inventory::supplierNames);
    }

    public void addItem(String sku, String name, String category, String unit, int openingQuantity,
                        int reorderLevel, BigDecimal unitCost, String supplierName) throws HotelException {
        auth.require(Permission.INVENTORY_MANAGE);
        InventoryItem item = new InventoryItem(sku, name, unit, openingQuantity, reorderLevel, Money.of(unitCost));
        Database.transact(c -> {
            long categoryId = inventory.categoryId(c, category);
            Long supplierId = supplierName == null ? null : inventory.supplierId(c, supplierName).orElse(null);
            long id = inventory.insertItem(c, item, categoryId, supplierId);
            audit.record(c, "STOCK_ITEM_ADDED", "INVENTORY_ITEM", id, sku + " " + name);
            return null;
        });
    }

    public void stockIn(String sku, int quantity, String reference) throws HotelException {
        auth.require(Permission.INVENTORY_MANAGE);
        long userId = SessionContext.require().getUser().getId();
        Database.transact(c -> {
            InventoryItem item = inventory.findBySku(c, sku).orElseThrow(() -> new ValidationException("Unknown SKU " + sku));
            item.stockIn(quantity);
            inventory.recordMovement(c, item.getId(), item.getQuantityOnHand(), "STOCK_IN", quantity, reference, userId);
            audit.record(c, "STOCK_IN", "INVENTORY_ITEM", item.getId(), sku + " +" + quantity);
            return null;
        });
    }

    public void stockOut(String sku, int quantity, String reference) throws HotelException {
        auth.require(Permission.INVENTORY_MANAGE);
        long userId = SessionContext.require().getUser().getId();
        Database.transact(c -> {
            InventoryItem item = inventory.findBySku(c, sku).orElseThrow(() -> new ValidationException("Unknown SKU " + sku));
            item.stockOut(quantity);
            inventory.recordMovement(c, item.getId(), item.getQuantityOnHand(), "STOCK_OUT", quantity, reference, userId);
            audit.record(c, "STOCK_OUT", "INVENTORY_ITEM", item.getId(), sku + " -" + quantity);
            return null;
        });
    }
}
```

## src/main/java/com/hotelmanagement/service/ReportService.java

```java
package com.hotelmanagement.service;

import com.hotelmanagement.exception.HotelException;
import com.hotelmanagement.model.Permission;
import com.hotelmanagement.report.ReportExporter;
import com.hotelmanagement.report.ReportGenerator;
import com.hotelmanagement.report.ReportLibrary;
import com.hotelmanagement.report.ReportTable;
import com.hotelmanagement.repository.Database;
import com.hotelmanagement.repository.ReportRepository;
import com.hotelmanagement.security.AuthorizationService;

import java.nio.file.Path;
import java.time.LocalDate;

/**
 * Dashboard figures, reports and exports (FR-02, FR-12). Financial reports need FINANCE_VIEW;
 * the others need REPORT_VIEW. Exports need REPORT_EXPORT.
 */
public final class ReportService {

    /** The report types offered on the reports screen. */
    public enum Kind {
        REVENUE("Revenue", true),
        OCCUPANCY("Room occupancy", false),
        PAYMENTS("Payments by method", true),
        BOOKINGS("Booking history", false),
        OUTSTANDING("Outstanding payments", true),
        ATTENDANCE("Staff attendance", false),
        INVENTORY("Low stock", false);

        private final String label;
        private final boolean financial;

        Kind(String label, boolean financial) {
            this.label = label;
            this.financial = financial;
        }

        public String label() {
            return label;
        }

        public boolean financial() {
            return financial;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    private final AuthorizationService auth;
    private final AuditService audit;
    private final ReportExporter exporter = new ReportExporter();

    public ReportService(AuthorizationService auth, AuditService audit) {
        this.auth = auth;
        this.audit = audit;
    }

    public ReportRepository.DashboardSnapshot dashboard() throws HotelException {
        auth.require(Permission.DASHBOARD_VIEW);
        return Database.read(c -> new ReportRepository().dashboard(c));
    }

    public ReportTable run(Kind kind, LocalDate from, LocalDate to) throws HotelException {
        auth.require(kind.financial() ? Permission.FINANCE_VIEW : Permission.REPORT_VIEW);
        ReportGenerator generator = generatorFor(kind);
        return generator.generate(from, to);
    }

    public void exportCsv(ReportTable table, Path file) throws HotelException {
        auth.require(Permission.REPORT_EXPORT);
        exporter.toCsv(table, file);
        logExport(table, "CSV");
    }

    public void exportPdf(ReportTable table, Path file, String hotelName) throws HotelException {
        auth.require(Permission.REPORT_EXPORT);
        exporter.toPdf(table, file, hotelName);
        logExport(table, "PDF");
    }

    private void logExport(ReportTable table, String format) throws HotelException {
        Database.transact(c -> {
            audit.record(c, "REPORT_EXPORTED", "REPORT", null, table.title() + " " + format);
            return null;
        });
    }

    private static ReportGenerator generatorFor(Kind kind) {
        return switch (kind) {
            case REVENUE -> ReportLibrary.revenue();
            case OCCUPANCY -> ReportLibrary.occupancy();
            case PAYMENTS -> ReportLibrary.payments();
            case BOOKINGS -> ReportLibrary.bookings();
            case OUTSTANDING -> ReportLibrary.outstanding();
            case ATTENDANCE -> ReportLibrary.attendance();
            case INVENTORY -> ReportLibrary.inventory();
        };
    }
}
```

## src/main/java/com/hotelmanagement/service/ReservationService.java

```java
package com.hotelmanagement.service;

import com.hotelmanagement.exception.HotelException;
import com.hotelmanagement.exception.InvalidReservationException;
import com.hotelmanagement.exception.RoomNotAvailableException;
import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.Permission;
import com.hotelmanagement.model.operations.Reservation;
import com.hotelmanagement.model.operations.ReservationStatus;
import com.hotelmanagement.model.room.Room;
import com.hotelmanagement.model.room.RoomStatus;
import com.hotelmanagement.model.value.DateRange;
import com.hotelmanagement.repository.Database;
import com.hotelmanagement.repository.GuestRepository;
import com.hotelmanagement.repository.ReservationRepository;
import com.hotelmanagement.repository.RoomRepository;
import com.hotelmanagement.security.AuthorizationService;
import com.hotelmanagement.security.SessionContext;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Booking, cancellation and date changes. Booking is the critical path for ADR-0002:
 * rooms are locked, the overlap is checked, and the rows are written in one transaction.
 */
public final class ReservationService {

    /** Everything the booking form collects. */
    public record BookingRequest(long guestId, DateRange stay, List<Long> roomIds, int adults, int children,
                                 Reservation.DiscountType discountType, java.math.BigDecimal discountValue,
                                 String specialRequests) {
    }

    private final ReservationRepository reservations = new ReservationRepository();
    private final RoomRepository rooms = new RoomRepository();
    private final GuestRepository guests = new GuestRepository();
    private final AuthorizationService auth;
    private final AuditService audit;

    public ReservationService(AuthorizationService auth, AuditService audit) {
        this.auth = auth;
        this.audit = audit;
    }

    public List<ReservationRepository.Summary> list(ReservationStatus status, String text) throws HotelException {
        auth.require(Permission.RESERVATION_VIEW);
        return Database.read(c -> reservations.list(c, status, text));
    }

    public Optional<Reservation> find(long id) throws HotelException {
        auth.require(Permission.RESERVATION_VIEW);
        return Database.read(c -> reservations.findById(c, id));
    }

    public Optional<Reservation> findByConfirmation(String confirmation) throws HotelException {
        auth.require(Permission.RESERVATION_VIEW);
        return Database.read(c -> reservations.findByConfirmation(c, confirmation));
    }

    /**
     * Creates a confirmed reservation. Throws RoomNotAvailableException when any room is
     * already held for any night of the stay. The check runs after the rows are locked.
     */
    public Reservation book(BookingRequest req) throws HotelException {
        auth.require(Permission.RESERVATION_MANAGE);
        long userId = SessionContext.require().getUser().getId();

        return Database.transact(c -> {
            validateRequest(req);
            if (guests.findById(c, req.guestId()).isEmpty()) {
                throw new ValidationException("Guest not found. Register the guest first.");
            }

            // 1. Lock the rooms in id order (ADR-0002, step 1).
            rooms.lockForBooking(c, req.roomIds());

            // 2. Check every requested room-night (ADR-0002, step 2).
            int held = reservations.countHeldNights(c, req.roomIds(), req.stay());
            if (held > 0) {
                throw new RoomNotAvailableException("One or more rooms are already booked for "
                        + req.stay() + ". Choose other dates or rooms.");
            }

            // 3. Build the aggregate from current room data (rates are locked here).
            Reservation r = new Reservation("TMP", req.guestId(), req.stay());
            r.setGuests(req.adults(), req.children());
            r.setDiscount(req.discountType(), req.discountValue());
            r.setSpecialRequests(req.specialRequests());
            int roomCount = req.roomIds().size();
            int perRoomNeeded = (req.adults() + req.children() + roomCount - 1) / roomCount;   // rounded up
            for (Long roomId : req.roomIds()) {
                Room room = rooms.findById(c, roomId)
                        .orElseThrow(() -> new ValidationException("Room " + roomId + " no longer exists"));
                if (!room.isActive() || room.getStatus() == RoomStatus.MAINTENANCE) {
                    throw new RoomNotAvailableException("Room " + room.getRoomNumber() + " is not open for booking");
                }
                if (room.getCapacity() < perRoomNeeded) {
                    throw new InvalidReservationException("Room " + room.getRoomNumber()
                            + " holds " + room.getCapacity() + " guests; split the party across rooms");
                }
                r.addRoom(new Reservation.RoomLine(roomId, room.getRoomNumber(), room.nightlyRate()));
            }

            // 4. Write reservation, rooms and room-nights (ADR-0002, step 3).
            long id = reservations.insert(c, r, userId, r.discountFor(r.roomCharge()));
            audit.record(c, "RESERVATION_CREATED", "RESERVATION", id, req.stay() + " rooms " + req.roomIds());
            return reservations.findById(c, id).orElseThrow();
        });
    }

    /** Cancels a reservation and releases its nights. Rooms that were reserved return to AVAILABLE. */
    public void cancel(long reservationId, String reason) throws HotelException {
        auth.require(Permission.RESERVATION_MANAGE);
        Database.transact(c -> {
            Reservation r = reservations.findById(c, reservationId)
                    .orElseThrow(() -> new ValidationException("Reservation not found"));
            r.cancel(reason);
            reservations.updateStatus(c, reservationId, ReservationStatus.CANCELLED, reason);
            reservations.releaseNights(c, reservationId);
            for (Reservation.RoomLine line : r.getRooms()) {
                Room room = rooms.findById(c, line.roomId()).orElseThrow();
                if (room.getStatus() == RoomStatus.RESERVED) {
                    rooms.updateStatus(c, line.roomId(), RoomStatus.AVAILABLE);
                }
            }
            audit.record(c, "RESERVATION_CANCELLED", "RESERVATION", reservationId, r.getConfirmationNumber() + ": " + reason);
            return null;
        });
    }

    /** Moves a confirmed stay to new dates, checking availability for the new range. */
    public void changeDates(long reservationId, DateRange newStay) throws HotelException {
        auth.require(Permission.RESERVATION_MANAGE);
        Database.transact(c -> {
            Reservation r = reservations.findById(c, reservationId)
                    .orElseThrow(() -> new ValidationException("Reservation not found"));
            r.changeStay(newStay);
            List<Long> roomIds = r.getRooms().stream().map(Reservation.RoomLine::roomId).toList();
            rooms.lockForBooking(c, roomIds);
            reservations.releaseNights(c, reservationId);          // free our own nights before checking
            if (reservations.countHeldNights(c, roomIds, newStay) > 0) {
                throw new RoomNotAvailableException("The rooms are not free for " + newStay + ".");
            }
            reservations.replaceStay(c, reservationId, newStay);
            audit.record(c, "RESERVATION_MODIFIED", "RESERVATION", reservationId, newStay.toString());
            return null;
        });
    }

    /** Marks confirmed bookings with a past arrival date as NO_SHOW and releases their rooms. Used by the nightly job. */
    public int markOverdueNoShows() throws HotelException {
        return Database.transact(c -> {
            int count = 0;
            for (Long id : reservations.overdueArrivals(c)) {
                Reservation r = reservations.findById(c, id).orElseThrow();
                r.moveTo(ReservationStatus.NO_SHOW);
                reservations.updateStatus(c, id, ReservationStatus.NO_SHOW, "Did not arrive");
                reservations.releaseNights(c, id);
                audit.recordSystem(c, "RESERVATION_NO_SHOW", r.getConfirmationNumber());
                count++;
            }
            return count;
        });
    }

    private void validateRequest(BookingRequest req) throws HotelException {
        if (req.stay().getStart().isBefore(LocalDate.now())) {
            throw new InvalidReservationException("Check-in date cannot be in the past");
        }
        if (req.roomIds() == null || req.roomIds().isEmpty()) {
            throw new InvalidReservationException("Select at least one room");
        }
        if (req.roomIds().size() != new ArrayList<>(req.roomIds()).stream().distinct().count()) {
            throw new InvalidReservationException("The same room cannot be selected twice");
        }
        if (req.adults() < 1) {
            throw new ValidationException("At least one adult is required");
        }
    }
}
```

## src/main/java/com/hotelmanagement/service/RestaurantService.java

```java
package com.hotelmanagement.service;

import com.hotelmanagement.exception.HotelException;
import com.hotelmanagement.exception.InvalidReservationException;
import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.Permission;
import com.hotelmanagement.model.billing.Invoice;
import com.hotelmanagement.model.billing.InvoiceItem;
import com.hotelmanagement.model.operations.RestaurantOrder;
import com.hotelmanagement.model.value.Money;
import com.hotelmanagement.repository.BillingRepository;
import com.hotelmanagement.repository.Database;
import com.hotelmanagement.repository.GuestRepository;
import com.hotelmanagement.repository.ReservationRepository;
import com.hotelmanagement.repository.RestaurantRepository;
import com.hotelmanagement.repository.SystemRepository;
import com.hotelmanagement.security.AuthorizationService;
import com.hotelmanagement.security.SessionContext;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

/**
 * Restaurant orders for rooms and tables (FR-09). Room orders are posted to the guest's open
 * invoice, which is how restaurant charges reach the bill at check-out.
 */
public final class RestaurantService {

    private final RestaurantRepository restaurant = new RestaurantRepository();
    private final ReservationRepository reservations = new ReservationRepository();
    private final BillingRepository billing = new BillingRepository();
    private final GuestRepository guests = new GuestRepository();
    private final SystemRepository system = new SystemRepository();
    private final AuthorizationService auth;
    private final AuditService audit;

    public RestaurantService(AuthorizationService auth, AuditService audit) {
        this.auth = auth;
        this.audit = audit;
    }

    public List<RestaurantRepository.MenuRow> menu(boolean availableOnly) throws HotelException {
        auth.require(Permission.RESTAURANT_ORDER);
        return Database.read(c -> restaurant.menu(c, availableOnly));
    }

    public List<RestaurantRepository.OrderRow> orders(String status) throws HotelException {
        auth.require(Permission.RESTAURANT_ORDER);
        return Database.read(c -> restaurant.listOrders(c, status));
    }

    public void setAvailability(long menuItemId, boolean available) throws HotelException {
        auth.require(Permission.MENU_MANAGE);
        Database.transact(c -> {
            restaurant.setMenuAvailability(c, menuItemId, available);
            audit.record(c, "MENU_AVAILABILITY", "MENU_ITEM", menuItemId, available ? "available" : "unavailable");
            return null;
        });
    }

    /**
     * Places an order for a room (which must have a guest checked in tonight) or a table.
     * quantities maps menu item id to quantity.
     */
    public String placeOrder(Long roomId, String tableLabel, Map<Long, Integer> quantities) throws HotelException {
        auth.require(Permission.RESTAURANT_ORDER);
        long userId = SessionContext.require().getUser().getId();
        return Database.transact(c -> {
            if (quantities.isEmpty()) {
                throw new InvalidReservationException("Add at least one item to the order");
            }
            if (roomId != null && reservations.activeReservationForRoomToday(c, roomId).isEmpty()) {
                throw new InvalidReservationException("No guest is checked in to this room tonight");
            }
            RestaurantOrder order = new RestaurantOrder("TMP", roomId, tableLabel);
            for (Map.Entry<Long, Integer> entry : quantities.entrySet()) {
                if (entry.getValue() == null || entry.getValue() < 1) {
                    throw new ValidationException("Quantity must be at least 1");
                }
                RestaurantRepository.MenuRow item = restaurant.findMenuItem(c, entry.getKey())
                        .orElseThrow(() -> new ValidationException("Menu item not found"));
                if (!item.available()) {
                    throw new InvalidReservationException(item.name() + " is not available today");
                }
                order.addLine(new RestaurantOrder.Line(item.id(), item.name(), entry.getValue(), item.price()));
            }
            long id = restaurant.insertOrder(c, order, userId);
            for (RestaurantOrder.Line line : order.getLines()) {
                restaurant.insertLine(c, id, line.menuItemId(), line);
            }
            restaurant.saveOrderState(c, id, "PLACED", order.total(), false);
            audit.record(c, "ORDER_PLACED", "RESTAURANT_ORDER", id, order.total().toString());
            return restaurant.findOrder(c, id).orElseThrow().getOrderNumber();
        });
    }

    /** Moves an order along PLACED, PREPARING, SERVED, or cancels it. */
    public void advance(long orderId, RestaurantOrder.Status next) throws HotelException {
        auth.require(Permission.RESTAURANT_ORDER);
        Database.transact(c -> {
            RestaurantOrder order = restaurant.findOrder(c, orderId)
                    .orElseThrow(() -> new ValidationException("Order not found"));
            order.advance(next);
            restaurant.saveOrderState(c, orderId, next.name(), order.total(), order.isPostedToInvoice());
            audit.record(c, "ORDER_" + next.name(), "RESTAURANT_ORDER", orderId, order.getOrderNumber());
            return null;
        });
    }

    /**
     * Posts a served order to the bill. Room orders go to the guest's open invoice (created if
     * needed). Table orders get their own walk-in invoice. Each order posts once.
     */
    public Invoice postToBill(long orderId) throws HotelException {
        auth.require(Permission.INVOICE_MANAGE);
        long userId = SessionContext.require().getUser().getId();
        return Database.transact(c -> {
            RestaurantOrder order = restaurant.findOrder(c, orderId)
                    .orElseThrow(() -> new ValidationException("Order not found"));
            if (order.getStatus() != RestaurantOrder.Status.SERVED) {
                throw new InvalidReservationException("Only a served order can be posted to a bill");
            }
            if (order.isPostedToInvoice()) {
                throw new InvalidReservationException("This order is already on a bill");
            }

            Invoice inv;
            if (order.getRoomId() != null) {
                long reservationId = reservations.activeReservationForRoomToday(c, order.getRoomId())
                        .orElseThrow(() -> new InvalidReservationException("No guest is checked in to this room"));
                var openId = billing.findOpenInvoiceForRoomStay(c, reservationId);
                if (openId.isPresent()) {
                    inv = billing.findById(c, openId.get()).orElseThrow();
                } else {
                    var reservation = reservations.findById(c, reservationId).orElseThrow();
                    inv = new Invoice("TMP", reservationId, reservation.getGuestId(),
                            SettingsService.taxRate(system.settings(c)));
                    billing.insertInvoice(c, inv, userId);
                }
            } else {
                inv = new Invoice("TMP", null, null, SettingsService.taxRate(system.settings(c)));
                billing.insertInvoice(c, inv, userId);
            }

            InvoiceItem item = new InvoiceItem(InvoiceItem.Type.RESTAURANT,
                    "Restaurant order " + order.getOrderNumber(), 1, order.total(), null, orderId);
            inv.addItem(item);
            billing.insertItem(c, inv.getId(), item);
            billing.saveTotals(c, inv);
            restaurant.saveOrderState(c, orderId, "SERVED", order.total(), true);
            audit.record(c, "ORDER_POSTED", "INVOICE", inv.getId(), order.getOrderNumber() + " " + order.total());
            return billing.findById(c, inv.getId()).orElseThrow();
        });
    }
}
```

## src/main/java/com/hotelmanagement/service/RoleAdminService.java

```java
package com.hotelmanagement.service;

import com.hotelmanagement.exception.HotelException;
import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.Permission;
import com.hotelmanagement.model.Role;
import com.hotelmanagement.repository.Database;
import com.hotelmanagement.repository.RoleRepository;
import com.hotelmanagement.security.AuthorizationService;

import java.util.EnumSet;
import java.util.Set;

/**
 * Lets an administrator change which permissions each role holds (FR-01: manage permissions).
 * The administrator's own user-management permission cannot be removed, so the system always
 * keeps one way back in.
 */
public final class RoleAdminService {

    private final RoleRepository roles = new RoleRepository();
    private final AuthorizationService auth;
    private final AuditService audit;

    public RoleAdminService(AuthorizationService auth, AuditService audit) {
        this.auth = auth;
        this.audit = audit;
    }

    public Set<Permission> granted(Role role) throws HotelException {
        auth.require(Permission.USER_MANAGE);
        return Database.read(c -> roles.grantedPermissions(c, role.name()));
    }

    public void save(Role role, Set<Permission> permissions) throws HotelException {
        auth.require(Permission.USER_MANAGE);
        Set<Permission> chosen = EnumSet.noneOf(Permission.class);
        chosen.addAll(permissions);
        if (role == Role.ADMIN && !chosen.contains(Permission.USER_MANAGE)) {
            throw new ValidationException("The administrator role must keep user management");
        }
        Database.transact(c -> {
            roles.replacePermissions(c, role.name(), chosen);
            audit.record(c, "ROLE_PERMISSIONS_CHANGED", "ROLE", null, role + " now has " + chosen.size() + " permissions");
            return null;
        });
    }
}
```

## src/main/java/com/hotelmanagement/service/RoomService.java

```java
package com.hotelmanagement.service;

import com.hotelmanagement.exception.HotelException;
import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.Permission;
import com.hotelmanagement.model.room.Room;
import com.hotelmanagement.model.room.RoomCategory;
import com.hotelmanagement.model.room.RoomFactory;
import com.hotelmanagement.model.room.RoomStatus;
import com.hotelmanagement.model.value.DateRange;
import com.hotelmanagement.model.value.Money;
import com.hotelmanagement.repository.Database;
import com.hotelmanagement.repository.ReservationRepository;
import com.hotelmanagement.repository.RoomRepository;
import com.hotelmanagement.security.AuthorizationService;

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Room catalogue, amenities, photos, availability search and status changes (FR-03, FR-05). */
public final class RoomService {

    /** Folder under the working directory where room photos are copied. */
    static final Path PHOTO_DIR = Path.of("uploads", "rooms");
    private static final long MAX_PHOTO_BYTES = 5L * 1024 * 1024;

    private final RoomRepository rooms = new RoomRepository();
    private final ReservationRepository reservations = new ReservationRepository();
    private final AuthorizationService auth;
    private final AuditService audit;

    public RoomService(AuthorizationService auth, AuditService audit) {
        this.auth = auth;
        this.audit = audit;
    }

    public List<Room> list(boolean includeInactive) throws HotelException {
        auth.require(Permission.ROOM_VIEW);
        return Database.read(c -> {
            List<Room> list = rooms.findAll(c, includeInactive);
            rooms.attachAmenities(c, list);
            return list;
        });
    }

    /** Rooms free for every night of the stay. Maintenance and inactive rooms are excluded. */
    public List<Room> searchAvailable(DateRange stay, RoomCategory category, int guests) throws HotelException {
        auth.require(Permission.ROOM_VIEW);
        return Database.read(c -> rooms.findAvailable(c, stay, category, guests));
    }

    /** Amenity names already used in the hotel, for suggestions. */
    public List<String> amenityCatalogue() throws HotelException {
        auth.require(Permission.ROOM_VIEW);
        return Database.read(rooms::amenityCatalogue);
    }

    public Room add(String roomNumber, RoomCategory category, int floor, BigDecimal price, int capacity,
                    String bedConfiguration, String description, List<String> amenities) throws HotelException {
        auth.require(Permission.ROOM_MANAGE);
        Room room = RoomFactory.create(category, roomNumber, floor, Money.of(price));
        room.setCapacity(capacity);
        room.setBedConfiguration(bedConfiguration);
        room.setDescription(description);
        room.setAmenities(cleanAmenities(amenities));
        return Database.transact(c -> {
            if (rooms.findByNumber(c, roomNumber).isPresent()) {
                throw new ValidationException("Room " + roomNumber + " already exists");
            }
            long typeId = rooms.roomTypeId(c, category);
            rooms.insert(c, room, typeId);
            rooms.saveAmenities(c, room.getId(), room.getAmenities());
            audit.record(c, "ROOM_ADDED", "ROOM", room.getId(), roomNumber + " " + category);
            return room;
        });
    }

    public void update(long roomId, BigDecimal price, int capacity, String bedConfiguration, String description,
                       boolean active, List<String> amenities) throws HotelException {
        auth.require(Permission.ROOM_MANAGE);
        List<String> names = cleanAmenities(amenities);
        Database.transact(c -> {
            Room room = rooms.findById(c, roomId).orElseThrow(() -> new ValidationException("Room not found"));
            room.setCapacity(capacity);
            room.setPricePerNight(Money.of(price));
            room.setBedConfiguration(bedConfiguration);
            room.setDescription(description);
            if (!active && room.isActive() && holdsFutureNights(c, roomId)) {
                throw new ValidationException("Room " + room.getRoomNumber() + " has future bookings and cannot be deactivated");
            }
            room.setActive(active);
            rooms.update(c, room, rooms.roomTypeId(c, room.getCategory()));
            rooms.saveAmenities(c, roomId, names);
            audit.record(c, "ROOM_UPDATED", "ROOM", roomId, "Room " + room.getRoomNumber()
                    + " price " + room.getPricePerNight() + " active " + active);
            return null;
        });
    }

    /**
     * Copies a photo into uploads/rooms and records it against the room. Only JPG and PNG
     * files up to 5 MB are accepted.
     */
    public Path addPhoto(long roomId, Path source, String caption) throws HotelException {
        auth.require(Permission.ROOM_MANAGE);
        String name = source.getFileName().toString().toLowerCase(Locale.ROOT);
        String ext = name.endsWith(".jpg") || name.endsWith(".jpeg") ? ".jpg"
                : name.endsWith(".png") ? ".png" : null;
        if (ext == null) {
            throw new ValidationException("Photos must be JPG or PNG files");
        }
        long size;
        try {
            size = Files.size(source);
        } catch (IOException e) {
            throw new ValidationException("Cannot read the selected photo");
        }
        if (size > MAX_PHOTO_BYTES) {
            throw new ValidationException("Photos must be 5 MB or smaller");
        }
        Path target = PHOTO_DIR.resolve(roomId + "-" + UUID.randomUUID() + ext);
        try {
            Files.createDirectories(PHOTO_DIR);
            Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new ValidationException("Could not save the photo: " + e.getMessage());
        }
        String relative = target.toString().replace('\\', '/');
        Database.transact(c -> {
            rooms.insertImage(c, roomId, relative, caption);
            audit.record(c, "ROOM_PHOTO_ADDED", "ROOM", roomId, relative);
            return null;
        });
        return target;
    }

    public List<Path> photos(long roomId) throws HotelException {
        auth.require(Permission.ROOM_VIEW);
        return Database.read(c -> rooms.imagePaths(c, roomId).stream().map(p -> Path.of(p)).toList());
    }

    /** Moves a room to a new status. The transition table is enforced by Room.changeStatus. */
    public void changeStatus(long roomId, RoomStatus next) throws HotelException {
        auth.require(Permission.ROOM_STATUS_UPDATE);
        Database.transact(c -> {
            Room room = rooms.findById(c, roomId).orElseThrow(() -> new ValidationException("Room not found"));
            RoomStatus from = room.getStatus();
            room.changeStatus(next);
            rooms.updateStatus(c, roomId, next);
            audit.record(c, "ROOM_STATUS", "ROOM", roomId, room.getRoomNumber() + " " + from + " -> " + next);
            return null;
        });
    }

    /** Room counts by status for the dashboard. */
    public java.util.Map<RoomStatus, Integer> countByStatus() throws HotelException {
        auth.require(Permission.ROOM_VIEW);
        return Database.read(rooms::countByStatus);
    }

    /** Trims, drops blanks and removes duplicates while keeping order. */
    static List<String> cleanAmenities(List<String> raw) {
        if (raw == null) {
            return List.of();
        }
        return raw.stream().filter(s -> s != null && !s.isBlank()).map(String::trim)
                .distinct().toList();
    }

    /** True when any room-night from today onward is held (checked over a five-year horizon). */
    private boolean holdsFutureNights(java.sql.Connection c, long roomId) throws java.sql.SQLException, ValidationException {
        DateRange horizon = new DateRange(LocalDate.now(), LocalDate.now().plusYears(5));
        return reservations.countHeldNights(c, List.of(roomId), horizon) > 0;
    }
}
```

## src/main/java/com/hotelmanagement/service/SettingsService.java

```java
package com.hotelmanagement.service;

import com.hotelmanagement.exception.HotelException;
import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.Permission;
import com.hotelmanagement.repository.Database;
import com.hotelmanagement.repository.SystemRepository;
import com.hotelmanagement.security.AuthorizationService;
import com.hotelmanagement.security.SessionContext;

import java.math.BigDecimal;
import java.util.Map;

/** Hotel settings. Each key has its own validation rule (FR-02, Phase 1 section 4.3). */
public final class SettingsService {

    private final SystemRepository repo = new SystemRepository();
    private final AuthorizationService auth;
    private final AuditService audit;

    public SettingsService(AuthorizationService auth, AuditService audit) {
        this.auth = auth;
        this.audit = audit;
    }

    public Map<String, String> all() throws HotelException {
        auth.require(Permission.SETTINGS_VIEW);
        return Database.read(repo::settings);
    }

    public void save(String key, String value) throws HotelException {
        auth.require(Permission.SETTINGS_MANAGE);
        String checked = validate(key, value == null ? "" : value.trim());
        long userId = SessionContext.require().getUser().getId();
        Database.transact(c -> {
            repo.saveSetting(c, key, checked, userId);
            audit.record(c, "SETTING_CHANGED", "SETTING", null, key + " = " + checked);
            return null;
        });
    }

    /** Tax rate as a BigDecimal, read from the database inside the caller's connection. */
    public static BigDecimal taxRate(Map<String, String> settings) {
        return new BigDecimal(settings.getOrDefault("billing.tax_rate", "0"));
    }

    static String validate(String key, String value) throws ValidationException {
        switch (key) {
            case "billing.tax_rate" -> {
                BigDecimal rate = parseDecimal(value, key);
                if (rate.signum() < 0 || rate.compareTo(BigDecimal.valueOf(100)) > 0) {
                    throw new ValidationException("Tax rate must be between 0 and 100");
                }
                return rate.toPlainString();
            }
            case "auth.max_failed_logins", "auth.lock_minutes", "auth.session_minutes", "housekeeping.stuck_hours" -> {
                int n = parseInt(value, key);
                if (n < 1 || n > 1440) {
                    throw new ValidationException("Value must be between 1 and 1440");
                }
                return String.valueOf(n);
            }
            case "checkin.default_time", "checkout.default_time" -> {
                if (!value.matches("([01]\\d|2[0-3]):[0-5]\\d")) {
                    throw new ValidationException("Time must be in 24-hour format HH:mm");
                }
                return value;
            }
            case "hotel.name" -> {
                if (value.isBlank() || value.length() > 120) {
                    throw new ValidationException("Hotel name is required (max 120 characters)");
                }
                return value;
            }
            case "hotel.currency" -> {
                if (!value.matches("[A-Z]{3}")) {
                    throw new ValidationException("Currency must be a 3-letter code such as BDT or USD");
                }
                return value;
            }
            default -> throw new ValidationException("Unknown setting: " + key);
        }
    }

    private static BigDecimal parseDecimal(String value, String key) throws ValidationException {
        try {
            return new BigDecimal(value);
        } catch (NumberFormatException e) {
            throw new ValidationException(key + " must be a number");
        }
    }

    private static int parseInt(String value, String key) throws ValidationException {
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException e) {
            throw new ValidationException(key + " must be a whole number");
        }
    }
}
```

## src/main/java/com/hotelmanagement/service/StaffService.java

```java
package com.hotelmanagement.service;

import com.hotelmanagement.exception.HotelException;
import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.Permission;
import com.hotelmanagement.model.operations.Employee;
import com.hotelmanagement.model.value.Money;
import com.hotelmanagement.repository.Database;
import com.hotelmanagement.repository.StaffRepository;
import com.hotelmanagement.security.AuthorizationService;
import com.hotelmanagement.security.SessionContext;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Employees, attendance, leave and performance (FR-10). Salary is hidden unless SALARY_VIEW is held. */
public final class StaffService {

    private final StaffRepository staff = new StaffRepository();
    private final AuthorizationService auth;
    private final AuditService audit;

    public StaffService(AuthorizationService auth, AuditService audit) {
        this.auth = auth;
        this.audit = audit;
    }

    public List<StaffRepository.EmployeeRow> employees() throws HotelException {
        auth.require(Permission.STAFF_MANAGE);
        boolean seeSalary = auth.can(Permission.SALARY_VIEW);
        return Database.read(c -> staff.listEmployees(c, seeSalary));
    }

    public List<String> departments() throws HotelException {
        auth.require(Permission.STAFF_MANAGE);
        return Database.read(staff::departmentNames);
    }

    public long addEmployee(String fullName, String designation, String department, BigDecimal salary,
                            LocalDate joinedOn) throws HotelException {
        auth.require(Permission.STAFF_MANAGE);
        Employee e = new Employee(fullName, designation, department, Money.of(salary), joinedOn, null);
        return Database.transact(c -> {
            long id = staff.insertEmployee(c, e, staff.departmentId(c, department));
            audit.record(c, "EMPLOYEE_ADDED", "EMPLOYEE", id, fullName);
            return id;
        });
    }

    /** Records today's attendance. Status is PRESENT, LATE, ABSENT or ON_LEAVE. */
    public void markAttendance(long employeeId, String status) throws HotelException {
        auth.require(Permission.STAFF_MANAGE);
        if (!List.of("PRESENT", "LATE", "ABSENT", "ON_LEAVE").contains(status)) {
            throw new ValidationException("Unknown attendance status " + status);
        }
        Database.transact(c -> {
            staff.upsertAttendance(c, employeeId, LocalDate.now(), status);
            audit.record(c, "ATTENDANCE", "EMPLOYEE", employeeId, status);
            return null;
        });
    }

    public List<String> attendanceToday() throws HotelException {
        auth.require(Permission.STAFF_MANAGE);
        return Database.read(c -> staff.attendanceFor(c, LocalDate.now()));
    }

    public long requestLeave(long employeeId, String type, LocalDate start, LocalDate end, String reason)
            throws HotelException {
        auth.require(Permission.STAFF_MANAGE);
        if (end.isBefore(start)) {
            throw new ValidationException("Leave end date cannot be before the start date");
        }
        return Database.transact(c -> {
            long id = staff.insertLeave(c, employeeId, type, start, end, reason);
            audit.record(c, "LEAVE_REQUESTED", "LEAVE", id, type + " " + start + " to " + end);
            return id;
        });
    }

    public List<StaffRepository.LeaveRow> leaves(String status) throws HotelException {
        auth.require(Permission.STAFF_MANAGE);
        return Database.read(c -> staff.listLeaves(c, status));
    }

    public void decideLeave(long leaveId, boolean approve) throws HotelException {
        auth.require(Permission.STAFF_MANAGE);
        long userId = SessionContext.require().getUser().getId();
        Database.transact(c -> {
            staff.decideLeave(c, leaveId, approve ? "APPROVED" : "REJECTED", userId);
            audit.record(c, approve ? "LEAVE_APPROVED" : "LEAVE_REJECTED", "LEAVE", leaveId, null);
            return null;
        });
    }

    public void recordPerformance(long employeeId, LocalDate start, LocalDate end, double score, String comment)
            throws HotelException {
        auth.require(Permission.STAFF_MANAGE);
        if (score < 0 || score > 100) {
            throw new ValidationException("Score must be between 0 and 100");
        }
        if (end.isBefore(start)) {
            throw new ValidationException("Period end cannot be before period start");
        }
        long userId = SessionContext.require().getUser().getId();
        Database.transact(c -> {
            staff.insertPerformance(c, employeeId, start, end, score, comment, userId);
            audit.record(c, "PERFORMANCE_RECORDED", "EMPLOYEE", employeeId, "score " + score);
            return null;
        });
    }
}
```

## src/main/java/com/hotelmanagement/service/UserAdminService.java

```java
package com.hotelmanagement.service;

import com.hotelmanagement.exception.HotelException;
import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.Permission;
import com.hotelmanagement.model.Role;
import com.hotelmanagement.model.user.User;
import com.hotelmanagement.model.user.UserFactory;
import com.hotelmanagement.repository.Database;
import com.hotelmanagement.repository.UserRepository;
import com.hotelmanagement.security.AuthorizationService;
import com.hotelmanagement.security.PasswordHasher;
import com.hotelmanagement.security.SessionContext;

import java.util.List;

/** Administrator tools: users, roles, unlocking accounts and resetting passwords (FR-01). */
public final class UserAdminService {

    private final UserRepository users = new UserRepository();
    private final PasswordHasher hasher;
    private final AuthorizationService auth;
    private final AuditService audit;

    public UserAdminService(PasswordHasher hasher, AuthorizationService auth, AuditService audit) {
        this.hasher = hasher;
        this.auth = auth;
        this.audit = audit;
    }

    public List<User> list() throws HotelException {
        auth.require(Permission.USER_MANAGE);
        return Database.read(users::findAll);
    }

    public long create(String username, String fullName, String email, Role role, String initialPassword)
            throws HotelException {
        auth.require(Permission.USER_MANAGE);
        User user = UserFactory.create(role, username, fullName);
        user.setEmail(email);
        user.setPasswordHash(hasher.hash(initialPassword));
        return Database.transact(c -> {
            if (users.findByUsername(c, username).isPresent()) {
                throw new ValidationException("Username " + username + " is already taken");
            }
            long id = users.insert(c, user);
            audit.record(c, "USER_CREATED", "USER", id, username + " as " + role);
            return id;
        });
    }

    public void updateProfile(User user, String fullName, String email, Role role, boolean active)
            throws HotelException {
        auth.require(Permission.USER_MANAGE);
        long me = SessionContext.require().getUser().getId();
        if (user.getId() == me && !active) {
            throw new ValidationException("You cannot deactivate your own account");
        }
        Database.transact(c -> {
            User current = users.findByUsername(c, user.getUsername()).orElseThrow();
            current.setFullName(fullName);
            current.setEmail(email);
            // Role change: rebuild the subclass so permissions follow the new role.
            User replacement = UserFactory.create(role, current.getUsername(), current.getFullName());
            replacement.setId(current.getId());
            replacement.setEmail(current.getEmail());
            replacement.setPasswordHash(current.getPasswordHash());
            replacement.setActive(active);
            users.updateProfile(c, replacement);
            audit.record(c, "USER_UPDATED", "USER", current.getId(), current.getUsername() + " " + role + " active=" + active);
            return null;
        });
    }

    public void resetPassword(User user, String newPassword) throws HotelException {
        auth.require(Permission.USER_MANAGE);
        String hash = hasher.hash(newPassword);
        Database.transact(c -> {
            users.updatePasswordHash(c, user.getId(), hash);
            audit.record(c, "PASSWORD_RESET", "USER", user.getId(), user.getUsername());
            return null;
        });
    }

    public void unlock(User user) throws HotelException {
        auth.require(Permission.USER_MANAGE);
        Database.transact(c -> {
            users.unlock(c, user.getId());
            audit.record(c, "USER_UNLOCKED", "USER", user.getId(), user.getUsername());
            return null;
        });
    }
}
```

## src/main/java/com/hotelmanagement/thread/MaintenanceScheduler.java

```java
package com.hotelmanagement.thread;

import com.hotelmanagement.exception.HotelException;
import com.hotelmanagement.repository.Database;
import com.hotelmanagement.repository.SystemRepository;
import com.hotelmanagement.service.AppServices;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Background checks that run while the app is open (Phase 1, section 8.6):
 *   - Confirmed bookings past their arrival date are marked NO_SHOW and their rooms released.
 *   - Cleaning tasks scheduled before today and still open raise a notification.
 * Results are posted to the UI through the callback, which must hop to the FX thread itself.
 */
public final class MaintenanceScheduler {

    private static final Logger LOG = Logger.getLogger(MaintenanceScheduler.class.getName());

    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "hms-maintenance");
        t.setDaemon(true);
        return t;
    });

    /** Runs immediately, then every 15 minutes. */
    public void start(Consumer<String> onMessage) {
        scheduler.scheduleAtFixedRate(() -> runOnce(onMessage), 0, 15, TimeUnit.MINUTES);
    }

    public void stop() {
        scheduler.shutdownNow();
    }

    void runOnce(Consumer<String> onMessage) {
        try {
            int noShows = AppServices.get().reservations.markOverdueNoShows();
            int overdueTasks = Database.read(c -> countOverdueTasks(c));
            if (noShows > 0) {
                onMessage.accept(noShows + " booking(s) marked as no-show and their rooms released");
            }
            if (overdueTasks > 0) {
                Database.transact(c -> {
                    new SystemRepository().notify(c, null, "Overdue housekeeping",
                            overdueTasks + " cleaning task(s) from earlier days are still open");
                    return null;
                });
                onMessage.accept(overdueTasks + " overdue housekeeping task(s)");
            }
        } catch (HotelException e) {
            LOG.log(Level.WARNING, "Maintenance check failed: " + e.getMessage(), e);
        }
    }

    private static int countOverdueTasks(java.sql.Connection c) throws java.sql.SQLException {
        try (var ps = c.prepareStatement(
                "SELECT COUNT(*) FROM housekeeping_tasks WHERE status IN ('PENDING','IN_PROGRESS') AND scheduled_date < CURDATE()");
             var rs = ps.executeQuery()) {
            rs.next();
            return rs.getInt(1);
        }
    }
}
```

## src/main/java/com/hotelmanagement/thread/TaskRunner.java

```java
package com.hotelmanagement.thread;

import javafx.application.Platform;
import javafx.concurrent.Task;

import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Consumer;

/**
 * Runs slow work (database calls, reports, exports) on a small pool of daemon threads, and delivers
 * the result back on the JavaFX Application Thread. This is the only place that starts worker
 * threads for the UI, so the threading rule from ADR-0001 holds across the application.
 */
public final class TaskRunner {

    private static final ExecutorService POOL = Executors.newFixedThreadPool(4, r -> {
        Thread t = new Thread(r, "hms-worker");
        t.setDaemon(true);
        return t;
    });

    private TaskRunner() {
    }

    /**
     * @param work      runs on a worker thread; must not touch JavaFX nodes
     * @param onSuccess runs on the FX thread with the result
     * @param onError   runs on the FX thread with the failure
     */
    public static <T> void run(Callable<T> work, Consumer<T> onSuccess, Consumer<Throwable> onError) {
        Task<T> task = new Task<>() {
            @Override
            protected T call() throws Exception {
                return work.call();
            }
        };
        task.setOnSucceeded(e -> onSuccess.accept(task.getValue()));
        task.setOnFailed(e -> onError.accept(task.getException()));
        POOL.execute(task);
    }

    /** Runs a job on the FX thread from any thread. Used for notifications from the scheduler. */
    public static void onFx(Runnable action) {
        Platform.runLater(action);
    }

    public static void shutdown() {
        POOL.shutdownNow();
    }
}
```

## src/main/java/com/hotelmanagement/ui/AdminView.java

```java
package com.hotelmanagement.ui;

import com.hotelmanagement.model.Permission;
import com.hotelmanagement.model.Role;
import com.hotelmanagement.model.user.User;
import com.hotelmanagement.repository.SystemRepository;
import com.hotelmanagement.service.AppServices;
import javafx.collections.FXCollections;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.Tab;
import javafx.scene.control.TabPane;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.VBox;

import java.util.List;
import java.util.Map;

/** Administration: users and roles, hotel settings, and the audit log (FR-01, FR-13). Tabs are shown by permission. */
public final class AdminView extends VBox {

    /** One settings row shown in the table. */
    public record SettingRow(String key, String value, String description) {
    }

    private final Shell shell;
    private final TableView<User> users = Ui.table();
    private final TableView<SettingRow> settings = Ui.table();
    private final TableView<SystemRepository.AuditRow> audit = Ui.table();

    public AdminView(Shell shell) {
        super(12);
        this.shell = shell;

        users.getColumns().addAll(
                Ui.col("Username", User::getUsername, 130),
                Ui.col("Full name", User::getFullName, 180),
                Ui.col("Role", u -> u.getRole().getDisplayName(), 150),
                Ui.col("Active", u -> u.isActive() ? "Yes" : "No", 70),
                Ui.col("Locked until", u -> u.getLockedUntil() == null ? "" : u.getLockedUntil().toLocalTime().withNano(0), 110),
                Ui.col("Last login", u -> u.getLastLoginAt() == null ? "Never" : u.getLastLoginAt().toLocalDate(), 110));

        settings.getColumns().addAll(
                Ui.col("Setting", SettingRow::key, 200),
                Ui.col("Value", SettingRow::value, 180),
                Ui.col("Description", SettingRow::description, 380));

        audit.getColumns().addAll(
                Ui.col("When", r -> r.at().toLocalDate() + " " + r.at().toLocalTime().withNano(0), 170),
                Ui.col("User", SystemRepository.AuditRow::user, 120),
                Ui.col("Action", SystemRepository.AuditRow::action, 170),
                Ui.col("Entity", r -> r.entityType() + (r.entityId() == null ? "" : " #" + r.entityId()), 150),
                Ui.col("Detail", SystemRepository.AuditRow::detail, 400));

        TabPane tabs = new TabPane();
        tabs.setTabClosingPolicy(TabPane.TabClosingPolicy.UNAVAILABLE);
        var auth = AppServices.get().auth;
        if (auth.can(Permission.USER_MANAGE)) {
            tabs.getTabs().add(usersTab());
        }
        if (auth.can(Permission.USER_MANAGE)) {
            tabs.getTabs().add(rolesTab());
        }
        if (auth.can(Permission.SETTINGS_VIEW)) {
            tabs.getTabs().add(settingsTab());
        }
        if (auth.can(Permission.AUDIT_VIEW)) {
            tabs.getTabs().add(auditTab());
        }
        tabs.getSelectionModel().selectedItemProperty().addListener((o, a, b) -> refresh());
        VBox.setVgrow(tabs, javafx.scene.layout.Priority.ALWAYS);
        getChildren().addAll(Ui.heading("Administration"), tabs);
        refresh();
    }

    public void refresh() {
        if (AppServices.get().auth.can(Permission.USER_MANAGE)) {
            Ui.async(() -> AppServices.get().users.list(), (List<User> rows) -> users.getItems().setAll(rows));
        }
        if (AppServices.get().auth.can(Permission.SETTINGS_VIEW)) {
            Ui.async(() -> AppServices.get().settings.all(), (Map<String, String> map) -> {
                settings.getItems().clear();
                map.forEach((k, v) -> settings.getItems().add(new SettingRow(k, v, "")));
            });
        }
        if (AppServices.get().auth.can(Permission.AUDIT_VIEW)) {
            Ui.async(() -> AppServices.get().audit.recent(300), (List<SystemRepository.AuditRow> rows) ->
                    audit.getItems().setAll(rows));
        }
    }

    private Tab usersTab() {
        VBox box = new VBox(10, Ui.toolbar(
                Ui.button("New user", this::newUser, "btn-primary"),
                Ui.button("Edit selected", this::editUser),
                Ui.button("Reset password", this::resetPassword),
                Ui.button("Unlock", this::unlock), Ui.spacer()), users);
        Tab tab = new Tab("Users and roles", box);
        tab.setClosable(false);
        return tab;
    }

    /** One row of the permission grid: a permission and whether the selected role holds it. */
    public static final class PermRow {
        private final Permission permission;
        private final javafx.beans.property.SimpleBooleanProperty granted;

        PermRow(Permission permission, boolean granted) {
            this.permission = permission;
            this.granted = new javafx.beans.property.SimpleBooleanProperty(granted);
        }

        public String name() {
            return permission.name();
        }

        public javafx.beans.property.SimpleBooleanProperty grantedProperty() {
            return granted;
        }
    }

    private Tab rolesTab() {
        TableView<PermRow> grid = new TableView<>();
        grid.setEditable(true);
        grid.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        javafx.scene.control.TableColumn<PermRow, String> nameCol = new javafx.scene.control.TableColumn<>("Permission");
        nameCol.setCellValueFactory(c -> new javafx.beans.property.SimpleStringProperty(c.getValue().name()));
        nameCol.setPrefWidth(320);
        javafx.scene.control.TableColumn<PermRow, Boolean> grantCol = new javafx.scene.control.TableColumn<>("Granted");
        grantCol.setCellValueFactory(c -> c.getValue().grantedProperty());
        grantCol.setCellFactory(javafx.scene.control.cell.CheckBoxTableCell.forTableColumn(grantCol));
        grantCol.setEditable(true);
        grid.getColumns().addAll(nameCol, grantCol);
        grid.setPlaceholder(new Label("Choose a role"));

        ComboBox<Role> role = new ComboBox<>(FXCollections.observableArrayList(Role.values()));
        role.setPromptText("Choose a role");
        role.setOnAction(e -> loadRole(role.getValue(), grid));
        role.setValue(Role.MANAGER);
        loadRole(Role.MANAGER, grid);
        javafx.scene.control.Button save = Ui.button("Save permissions", () -> savePermissions(role.getValue(), grid), "btn-primary");

        VBox box = new VBox(10, Ui.toolbar(new Label("Role"), role, Ui.spacer(), save),
                Ui.muted("Changes apply the next time each user signs in. The administrator must keep user management."),
                grid);
        VBox.setVgrow(grid, javafx.scene.layout.Priority.ALWAYS);
        Tab tab = new Tab("Role permissions", box);
        tab.setClosable(false);
        return tab;
    }

    private void loadRole(Role role, TableView<PermRow> grid) {
        if (role == null) {
            return;
        }
        Ui.async(() -> AppServices.get().roleAdmin.granted(role), (java.util.Set<Permission> granted) -> {
            grid.getItems().setAll(java.util.Arrays.stream(Permission.values())
                    .map(p -> new PermRow(p, granted.contains(p))).toList());
        });
    }

    private void savePermissions(Role role, TableView<PermRow> grid) {
        if (role == null) {
            Ui.info("Choose a role first");
            return;
        }
        java.util.Set<Permission> chosen = java.util.EnumSet.noneOf(Permission.class);
        for (PermRow row : grid.getItems()) {
            if (row.grantedProperty().get()) {
                chosen.add(Permission.valueOf(row.name()));
            }
        }
        if (!Ui.confirm("Save " + chosen.size() + " permissions for " + role.getDisplayName() + "?")) {
            return;
        }
        Ui.async(() -> {
            AppServices.get().roleAdmin.save(role, chosen);
            return null;
        }, x -> shell.toast("Permissions saved for " + role.getDisplayName(), false));
    }

    private Tab settingsTab() {
        VBox box = new VBox(10, Ui.toolbar(Ui.button("Edit selected", this::editSetting, "btn-primary"), Ui.spacer()), settings);
        Tab tab = new Tab("Hotel settings", box);
        tab.setClosable(false);
        return tab;
    }

    private Tab auditTab() {
        VBox box = new VBox(10, Ui.toolbar(Ui.button("Refresh", this::refresh), Ui.spacer()), audit);
        Tab tab = new Tab("Audit log", box);
        tab.setClosable(false);
        return tab;
    }

    private void newUser() {
        TextField username = new TextField();
        TextField fullName = new TextField();
        TextField email = new TextField();
        ComboBox<Role> role = new ComboBox<>(FXCollections.observableArrayList(Role.values()));
        role.setValue(Role.RECEPTIONIST);
        PasswordField password = new PasswordField();
        password.setPromptText("At least 8 characters, letters and digits");
        GridPane g = Ui.form();
        g.addRow(0, new Label("Username *"), username);
        g.addRow(1, new Label("Full name *"), fullName);
        g.addRow(2, new Label("Email"), email);
        g.addRow(3, new Label("Role *"), role);
        g.addRow(4, new Label("Initial password *"), password);
        Ui.dialog("New user", g).showAndWait().filter(ok -> ok).ifPresent(ok -> Ui.async(() ->
                AppServices.get().users.create(username.getText(), fullName.getText(), email.getText(),
                        role.getValue(), password.getText()), id -> {
            shell.toast("User " + username.getText() + " created", false);
            refresh();
        }));
    }

    private User selectedUser() {
        User u = users.getSelectionModel().getSelectedItem();
        if (u == null) {
            Ui.info("Select a user first");
        }
        return u;
    }

    private void editUser() {
        User u = selectedUser();
        if (u == null) {
            return;
        }
        TextField fullName = new TextField(u.getFullName());
        TextField email = new TextField(u.getEmail() == null ? "" : u.getEmail());
        ComboBox<Role> role = new ComboBox<>(FXCollections.observableArrayList(Role.values()));
        role.setValue(u.getRole());
        CheckBox active = new CheckBox("Account is active");
        active.setSelected(u.isActive());
        GridPane g = Ui.form();
        g.addRow(0, new Label("Full name"), fullName);
        g.addRow(1, new Label("Email"), email);
        g.addRow(2, new Label("Role"), role);
        g.add(active, 1, 3);
        Ui.dialog("Edit " + u.getUsername(), g).showAndWait().filter(ok -> ok).ifPresent(ok -> Ui.async(() -> {
            AppServices.get().users.updateProfile(u, fullName.getText(), email.getText(), role.getValue(), active.isSelected());
            return null;
        }, x -> {
            shell.toast("User " + u.getUsername() + " saved", false);
            refresh();
        }));
    }

    private void resetPassword() {
        User u = selectedUser();
        if (u == null) {
            return;
        }
        PasswordField password = new PasswordField();
        GridPane g = Ui.form();
        g.addRow(0, new Label("New password"), password);
        Ui.dialog("Reset password for " + u.getUsername(), g).showAndWait().filter(ok -> ok).ifPresent(ok -> Ui.async(() -> {
            AppServices.get().users.resetPassword(u, password.getText());
            return null;
        }, x -> shell.toast("Password reset for " + u.getUsername(), false)));
    }

    private void unlock() {
        User u = selectedUser();
        if (u == null) {
            return;
        }
        Ui.async(() -> {
            AppServices.get().users.unlock(u);
            return null;
        }, x -> {
            shell.toast(u.getUsername() + " unlocked", false);
            refresh();
        });
    }

    private void editSetting() {
        SettingRow row = settings.getSelectionModel().getSelectedItem();
        if (row == null) {
            Ui.info("Select a setting first");
            return;
        }
        TextField value = new TextField(row.value());
        GridPane g = Ui.form();
        g.addRow(0, new Label(row.key()), value);
        Ui.dialog("Edit setting", g).showAndWait().filter(ok -> ok).ifPresent(ok -> Ui.async(() -> {
            AppServices.get().settings.save(row.key(), value.getText());
            return null;
        }, x -> {
            shell.toast(row.key() + " saved", false);
            refresh();
        }));
    }
}
```

## src/main/java/com/hotelmanagement/ui/BillingView.java

```java
package com.hotelmanagement.ui;

import com.hotelmanagement.model.Permission;
import com.hotelmanagement.model.billing.InvoiceItem;
import com.hotelmanagement.model.billing.InvoiceStatus;
import com.hotelmanagement.model.billing.PaymentMethod;
import com.hotelmanagement.repository.BillingRepository;
import com.hotelmanagement.repository.BillingRepository.InvoiceSummary;
import com.hotelmanagement.repository.BillingRepository.PaymentRow;
import com.hotelmanagement.service.AppServices;
import com.hotelmanagement.service.BillingService.InvoiceDetail;
import javafx.collections.FXCollections;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

import java.math.BigDecimal;
import java.util.List;

/** Invoices, payment history, payments, refunds and added charges (FR-07). */
public final class BillingView extends VBox {

    private final Shell shell;
    private final TableView<InvoiceSummary> table = Ui.table();
    private final TextArea detail = new TextArea();
    private final ComboBox<InvoiceStatus> filter = new ComboBox<>(FXCollections.observableArrayList(InvoiceStatus.values()));
    private final TextField search = Ui.search("Invoice number or guest");
    private InvoiceDetail current;

    public BillingView(Shell shell) {
        super(12);
        this.shell = shell;
        filter.setPromptText("All statuses");
        filter.setOnAction(e -> refresh());
        search.setOnAction(e -> refresh());
        detail.setEditable(false);
        detail.setPrefRowCount(14);
        detail.getStyleClass().add("detail-text");

        table.getColumns().addAll(
                Ui.col("Invoice", InvoiceSummary::number, 170),
                Ui.col("Guest", InvoiceSummary::guestName, 180),
                Ui.col("Status", InvoiceSummary::status, 120),
                Ui.col("Total", s -> s.total().format(), 110),
                Ui.col("Paid", s -> s.paid().format(), 110),
                Ui.col("Balance", s -> s.balance().format(), 110));
        table.getSelectionModel().selectedItemProperty().addListener((o, a, b) -> {
            if (b != null) {
                loadDetail(b.id());
            }
        });

        HBox bar = Ui.toolbar(search, filter, Ui.button("Search", this::refresh), Ui.spacer());
        if (AppServices.get().auth.can(Permission.PAYMENT_MANAGE)) {
            bar.getChildren().add(Ui.button("Record payment", this::payment, "btn-primary"));
        }
        if (AppServices.get().auth.can(Permission.REFUND_MANAGE)) {
            bar.getChildren().add(Ui.button("Refund", this::refund, "btn-danger"));
        }
        if (AppServices.get().auth.can(Permission.INVOICE_MANAGE)) {
            bar.getChildren().add(Ui.button("Add charge", this::addCharge));
        }
        getChildren().addAll(Ui.heading("Billing"), bar, table, Ui.muted("Selected invoice"), detail);
        refresh();
    }

    public void refresh() {
        InvoiceStatus status = filter.getValue();
        String text = search.getText();
        Ui.async(() -> AppServices.get().billing.list(status, text),
                (List<InvoiceSummary> list) -> table.getItems().setAll(list));
    }

    private void loadDetail(long invoiceId) {
        Ui.async(() -> AppServices.get().billing.detail(invoiceId), d -> {
            current = d;
            detail.setText(render(d));
        });
    }

    private String render(InvoiceDetail d) {
        var inv = d.invoice();
        StringBuilder sb = new StringBuilder();
        sb.append("Invoice ").append(inv.getInvoiceNumber()).append("   Status: ").append(inv.getStatus()).append('\n');
        sb.append("----------------------------------------------------------------\n");
        for (InvoiceItem item : inv.getItems()) {
            sb.append(String.format("%-48s %4d x %10s = %12s%n", item.getDescription(), item.getQuantity(),
                    item.getUnitPrice().format(), item.lineTotal().format()));
        }
        sb.append("----------------------------------------------------------------\n");
        sb.append(String.format("%-48s %30s%n", "Subtotal", inv.subtotal().format()));
        sb.append(String.format("%-48s %30s%n", "Discount", "- " + inv.getDiscount().format()));
        sb.append(String.format("%-48s %30s%n", "Tax (" + inv.getTaxRate().stripTrailingZeros().toPlainString() + "%)", inv.taxAmount().format()));
        sb.append(String.format("%-48s %30s%n", "Total", inv.total().format()));
        sb.append(String.format("%-48s %30s%n", "Paid", inv.paidAmount().format()));
        sb.append(String.format("%-48s %30s%n", "Balance due", inv.balanceDue().format()));
        sb.append("\nPayments\n");
        for (PaymentRow p : d.payments()) {
            sb.append(String.format("  %s  %-18s %12s  %s%n", p.paidAt().toString().replace('T', ' ').substring(0, 16),
                    p.method().getDisplayName(), p.amount().format(), p.reference() == null ? "" : p.reference()));
        }
        if (d.payments().isEmpty()) {
            sb.append("  none yet\n");
        }
        return sb.toString();
    }

    private InvoiceSummary selectedInvoice() {
        InvoiceSummary s = table.getSelectionModel().getSelectedItem();
        if (s == null) {
            Ui.info("Select an invoice first");
        }
        return s;
    }

    private void payment() {
        InvoiceSummary s = selectedInvoice();
        if (s == null) {
            return;
        }
        ComboBox<PaymentMethod> method = new ComboBox<>(FXCollections.observableArrayList(PaymentMethod.values()));
        method.setValue(PaymentMethod.CASH);
        TextField amount = new TextField(s.balance().toString());
        TextField reference = new TextField();
        reference.setPromptText("Receipt, card last 4, bank or mobile reference");
        GridPane g = Ui.form();
        g.addRow(0, new Label("Method"), method);
        g.addRow(1, new Label("Amount"), amount);
        g.addRow(2, new Label("Reference"), reference);
        g.add(Ui.muted("Balance due: " + s.balance().format()), 1, 3);
        Ui.dialog("Record payment for " + s.number(), g).showAndWait().filter(ok -> ok).ifPresent(ok -> {
            BigDecimal value;
            try {
                value = new BigDecimal(amount.getText().trim());
            } catch (NumberFormatException e) {
                Ui.error("Amount must be a number");
                return;
            }
            if (!Ui.confirm("Record " + value + " by " + method.getValue().getDisplayName() + "?")) {
                return;
            }
            Ui.async(() -> AppServices.get().billing.recordPayment(s.id(), method.getValue(), value, reference.getText()),
                    inv -> {
                        shell.toast("Payment recorded. Balance now " + inv.balanceDue().format(), false);
                        refresh();
                        loadDetail(s.id());
                    });
        });
    }

    private void refund() {
        InvoiceSummary s = selectedInvoice();
        if (s == null) {
            return;
        }
        Ui.async(() -> AppServices.get().billing.refundable(s.id()), (List<PaymentRow> payments) -> {
            if (payments.isEmpty()) {
                Ui.info("No payment on this invoice can be refunded");
                return;
            }
            ComboBox<PaymentRow> source = new ComboBox<>(FXCollections.observableArrayList(payments));
            source.setValue(payments.get(0));
            source.setConverter(new javafx.util.StringConverter<>() {
                @Override
                public String toString(PaymentRow p) {
                    return p == null ? "" : p.method().getDisplayName() + " " + p.amount().format() + " available";
                }

                @Override
                public PaymentRow fromString(String s) {
                    return null;
                }
            });
            TextField amount = new TextField(source.getValue().amount().toString());
            TextField reason = new TextField();
            reason.setPromptText("Reason is required");
            GridPane g = Ui.form();
            g.addRow(0, new Label("Payment"), source);
            g.addRow(1, new Label("Amount"), amount);
            g.addRow(2, new Label("Reason *"), reason);
            Ui.dialog("Refund on " + s.number(), g).showAndWait().filter(ok -> ok).ifPresent(ok -> {
                BigDecimal value;
                try {
                    value = new BigDecimal(amount.getText().trim());
                } catch (NumberFormatException e) {
                    Ui.error("Amount must be a number");
                    return;
                }
                long paymentId = source.getValue().id();
                String why = reason.getText();
                if (!Ui.confirm("Refund " + value + "? This cannot be undone from the app.")) {
                    return;
                }
                Ui.async(() -> AppServices.get().billing.refund(s.id(), paymentId, value, why), inv -> {
                    shell.toast("Refund recorded. Balance now " + inv.balanceDue().format(), false);
                    refresh();
                    loadDetail(s.id());
                });
            });
        });
    }

    private void addCharge() {
        InvoiceSummary s = selectedInvoice();
        if (s == null) {
            return;
        }
        TextField description = new TextField();
        description.setPromptText("For example: laundry, extra bed");
        TextField quantity = new TextField("1");
        TextField unit = new TextField();
        GridPane g = Ui.form();
        g.addRow(0, new Label("Description *"), description);
        g.addRow(1, new Label("Quantity"), quantity);
        g.addRow(2, new Label("Unit price"), unit);
        Ui.dialog("Add charge to " + s.number(), g).showAndWait().filter(ok -> ok).ifPresent(ok -> {
            int qty;
            BigDecimal price;
            try {
                qty = Integer.parseInt(quantity.getText().trim());
                price = new BigDecimal(unit.getText().trim());
            } catch (NumberFormatException e) {
                Ui.error("Quantity must be a whole number and unit price a number");
                return;
            }
            Ui.async(() -> AppServices.get().billing.addCharge(s.id(), description.getText(), qty, price), inv -> {
                shell.toast("Charge added", false);
                refresh();
                loadDetail(s.id());
            });
        });
    }
}
```

## src/main/java/com/hotelmanagement/ui/DashboardView.java

```java
package com.hotelmanagement.ui;

import com.hotelmanagement.model.room.RoomStatus;
import com.hotelmanagement.repository.ReportRepository;
import com.hotelmanagement.service.AppServices;
import javafx.geometry.Insets;
import javafx.scene.chart.BarChart;
import javafx.scene.chart.CategoryAxis;
import javafx.scene.chart.LineChart;
import javafx.scene.chart.NumberAxis;
import javafx.scene.chart.XYChart;
import javafx.scene.control.Label;
import javafx.scene.layout.FlowPane;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

import java.util.Map;

/**
 * Dashboard: every number and chart comes from a database query, loaded on a worker thread
 * (Phase 1, FR-02; NFR-02).
 */
public final class DashboardView extends VBox {

    private final Shell shell;
    private final FlowPane cards = new FlowPane(14, 14);
    private final BarChart<String, Number> revenueChart;
    private final LineChart<String, Number> occupancyChart;
    private final VBox recent = new VBox(6);
    private final VBox activity = new VBox(6);

    public DashboardView(Shell shell) {
        super(16);
        this.shell = shell;
        setPadding(new Insets(0));

        CategoryAxis monthAxis = new CategoryAxis();
        NumberAxis revenueAxis = new NumberAxis();
        revenueChart = new BarChart<>(monthAxis, revenueAxis);
        revenueChart.setTitle("Monthly revenue (last 6 months)");
        revenueChart.setLegendVisible(false);
        revenueChart.setAnimated(false);

        CategoryAxis dayAxis = new CategoryAxis();
        NumberAxis occAxis = new NumberAxis();
        occAxis.setLabel("Rooms occupied");
        occupancyChart = new LineChart<>(dayAxis, occAxis);
        occupancyChart.setTitle("Occupied rooms (last 7 days)");
        occupancyChart.setLegendVisible(false);
        occupancyChart.setAnimated(false);

        GridPane charts = new GridPane();
        charts.setHgap(16);
        charts.add(revenueChart, 0, 0);
        charts.add(occupancyChart, 1, 0);
        GridPane.setHgrow(revenueChart, javafx.scene.layout.Priority.ALWAYS);
        GridPane.setHgrow(occupancyChart, javafx.scene.layout.Priority.ALWAYS);
        revenueChart.setPrefHeight(300);
        occupancyChart.setPrefHeight(300);

        HBox lists = new HBox(24, section("Recent reservations", recent), section("Recent activity", activity));
        lists.setPadding(new Insets(8, 0, 0, 0));

        getChildren().addAll(Ui.heading("Dashboard"), cards, charts, lists);
        refresh();
    }

    public void refresh() {
        Ui.async(() -> AppServices.get().reports.dashboard(), snap -> {
            cards.getChildren().clear();
            Map<RoomStatus, Integer> r = snap.roomCounts();
            VBox lowStock = card("Low-stock items", "—");
            if (AppServices.get().auth.can(com.hotelmanagement.model.Permission.INVENTORY_MANAGE)) {
                Ui.async(() -> AppServices.get().inventory.items(true), items -> {
                    ((Label) lowStock.getChildren().get(1)).setText(String.valueOf(items.size()));
                });
                cards.getChildren().add(lowStock);
            }
            cards.getChildren().addAll(
                    card("Available rooms", String.valueOf(r.getOrDefault(RoomStatus.AVAILABLE, 0))),
                    card("Occupied rooms", String.valueOf(r.getOrDefault(RoomStatus.OCCUPIED, 0))),
                    card("Reserved rooms", String.valueOf(r.getOrDefault(RoomStatus.RESERVED, 0))),
                    card("Cleaning", String.valueOf(r.getOrDefault(RoomStatus.CLEANING, 0))),
                    card("Under maintenance", String.valueOf(r.getOrDefault(RoomStatus.MAINTENANCE, 0))),
                    card("Check-ins today", String.valueOf(snap.checkInsToday())),
                    card("Check-outs today", String.valueOf(snap.checkOutsToday())),
                    card("Revenue this month", snap.revenueThisMonth().format()),
                    card("Pending payments", snap.pendingPayments().format()));

            XYChart.Series<String, Number> rev = new XYChart.Series<>();
            for (ReportRepository.Point p : snap.monthlyRevenue()) {
                rev.getData().add(new XYChart.Data<>(p.label(), p.money().toBigDecimal()));
            }
            revenueChart.getData().setAll(rev);

            XYChart.Series<String, Number> occ = new XYChart.Series<>();
            for (ReportRepository.Point p : snap.occupancyLast7Days()) {
                occ.getData().add(new XYChart.Data<>(p.label(), p.count()));
            }
            occupancyChart.getData().setAll(occ);

            recent.getChildren().setAll(snap.recentReservations().stream().map(Ui::muted).toList());
            activity.getChildren().setAll(snap.recentActivity().stream().map(Ui::muted).toList());
            if (snap.recentReservations().isEmpty()) {
                recent.getChildren().add(Ui.muted("No reservations yet"));
            }
            if (snap.recentActivity().isEmpty()) {
                activity.getChildren().add(Ui.muted("No activity yet"));
            }
        });
    }

    private static VBox card(String title, String value) {
        Label t = new Label(title);
        t.getStyleClass().add("card-title");
        Label v = new Label(value);
        v.getStyleClass().add("card-value");
        VBox box = new VBox(4, t, v);
        box.getStyleClass().add("stat-card");
        box.setPrefWidth(210);
        return box;
    }

    private static VBox section(String title, VBox body) {
        Label t = new Label(title);
        t.getStyleClass().add("section-title");
        VBox box = new VBox(8, t, body);
        box.setPrefWidth(520);
        return box;
    }
}
```

## src/main/java/com/hotelmanagement/ui/GuestsView.java

```java
package com.hotelmanagement.ui;

import com.hotelmanagement.model.operations.Guest;
import com.hotelmanagement.model.Permission;
import com.hotelmanagement.service.AppServices;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

import java.util.List;

/** Guest register, profile editing and search (FR-04). */
public final class GuestsView extends VBox {

    private final Shell shell;
    private final TableView<Guest> table = Ui.table();
    private final TextField search = Ui.search("Name, phone, email or ID number");

    public GuestsView(Shell shell) {
        super(12);
        this.shell = shell;
        table.getColumns().addAll(
                Ui.col("Name", Guest::getFullName, 200),
                Ui.col("Phone", Guest::getPhone, 150),
                Ui.col("Email", Guest::getEmail, 200),
                Ui.col("Nationality", Guest::getNationality, 110),
                Ui.col("ID", g -> g.getIdType() == null ? "Not recorded" : g.getIdType() + " " + g.getIdNumber(), 200));

        search.setOnAction(e -> refresh());
        HBox bar = Ui.toolbar(search, Ui.button("Search", this::refresh), Ui.spacer());
        if (AppServices.get().auth.can(Permission.GUEST_MANAGE)) {
            bar.getChildren().addAll(Ui.button("Register guest", this::register, "btn-primary"),
                    Ui.button("Edit selected", this::edit));
        }
        bar.getChildren().add(Ui.button("History and balance", this::history));
        getChildren().addAll(Ui.heading("Guests"), bar, table);
        refresh();
    }

    private void history() {
        Guest selected = table.getSelectionModel().getSelectedItem();
        if (selected == null) {
            Ui.info("Select a guest first");
            return;
        }
        Ui.async(() -> AppServices.get().guests.history(selected.getId()), h -> {
            StringBuilder sb = new StringBuilder();
            sb.append("Outstanding balance: ").append(h.outstanding().format()).append("\n\n");
            if (h.stays().isEmpty()) {
                sb.append("No stays on record.");
            }
            for (var r : h.stays()) {
                sb.append(r.getConfirmationNumber()).append("  ")
                        .append(r.getStay().getStart()).append(" to ").append(r.getStay().getEnd())
                        .append("  ").append(r.getStatus()).append('\n');
            }
            Ui.info(selected.getFullName() + "\n" + sb);
        });
    }

    public void refresh() {
        String text = search.getText();
        Ui.async(() -> AppServices.get().guests.search(text), (List<Guest> list) -> table.getItems().setAll(list));
    }

    private void register() {
        GuestForm form = new GuestForm(null);
        form.dialog().showAndWait().filter(ok -> ok).ifPresent(ok -> Ui.async(() -> form.save(),
                g -> {
                    shell.toast("Guest " + g.getFullName() + " registered", false);
                    refresh();
                }));
    }

    private void edit() {
        Guest selected = table.getSelectionModel().getSelectedItem();
        if (selected == null) {
            Ui.info("Select a guest first");
            return;
        }
        GuestForm form = new GuestForm(selected);
        form.dialog().showAndWait().filter(ok -> ok).ifPresent(ok -> Ui.async(() -> {
            form.saveEdit();
            return selected;
        }, g -> {
            shell.toast("Guest " + g.getFullName() + " saved", false);
            refresh();
        }));
    }

    /** Form shared by register and edit. */
    private static final class GuestForm {
        private final Guest existing;
        private final TextField name = new TextField();
        private final TextField phone = new TextField();
        private final TextField email = new TextField();
        private final TextField address = new TextField();
        private final TextField nationality = new TextField();
        private final ComboBox<Guest.IdType> idType = new ComboBox<>(javafx.collections.FXCollections.observableArrayList(Guest.IdType.values()));
        private final TextField idNumber = new TextField();

        GuestForm(Guest existing) {
            this.existing = existing;
            if (existing != null) {
                name.setText(existing.getFullName());
                phone.setText(existing.getPhone());
                email.setText(existing.getEmail());
                address.setText(existing.getAddress());
                nationality.setText(existing.getNationality());
                idType.setValue(existing.getIdType());
                idNumber.setText(existing.getIdNumber());
            }
        }

        javafx.scene.control.Dialog<Boolean> dialog() {
            GridPane g = Ui.form();
            String[] labels = {"Full name *", "Phone *", "Email", "Address", "Nationality", "ID type", "ID number"};
            javafx.scene.Node[] fields = {name, phone, email, address, nationality, idType, idNumber};
            for (int i = 0; i < labels.length; i++) {
                g.addRow(i, new Label(labels[i]), fields[i]);
            }
            g.add(Ui.muted("ID type and number are both required before check-in."), 1, labels.length);
            return Ui.dialog(existing == null ? "Register guest" : "Edit guest", g);
        }

        Guest save() throws Exception {
            Guest g = build();
            return AppServices.get().guests.register(g.getFullName(), g.getPhone(), g.getEmail(), g.getAddress(),
                    g.getNationality(), idType.getValue(), idNumber.getText());
        }

        void saveEdit() throws Exception {
            Guest g = build();
            g.setId(existing.getId());
            AppServices.get().guests.update(g);
        }

        private Guest build() throws Exception {
            Guest g = new Guest(name.getText(), phone.getText());
            g.setEmail(email.getText());
            g.setAddress(address.getText());
            g.setNationality(nationality.getText());
            g.setIdentity(idType.getValue(), idNumber.getText());
            return g;
        }
    }
}
```

## src/main/java/com/hotelmanagement/ui/HousekeepingView.java

```java
package com.hotelmanagement.ui;

import com.hotelmanagement.model.Permission;
import com.hotelmanagement.model.operations.HousekeepingTask;
import com.hotelmanagement.model.operations.MaintenanceRequest;
import com.hotelmanagement.model.room.Room;
import com.hotelmanagement.repository.HousekeepingRepository.MaintenanceRow;
import com.hotelmanagement.repository.HousekeepingRepository.TaskRow;
import com.hotelmanagement.repository.StaffRepository.EmployeeRow;
import com.hotelmanagement.service.AppServices;
import javafx.collections.FXCollections;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

import java.time.LocalDate;
import java.util.List;

/** Cleaning tasks, room readiness and maintenance requests (FR-08). */
public final class HousekeepingView extends VBox {

    private final Shell shell;
    private final TableView<TaskRow> tasks = Ui.table();
    private final TableView<MaintenanceRow> faults = Ui.table();
    private final ComboBox<String> statusFilter = new ComboBox<>(FXCollections.observableArrayList("PENDING", "IN_PROGRESS", "DONE"));

    public HousekeepingView(Shell shell) {
        super(12);
        this.shell = shell;
        statusFilter.setPromptText("Open tasks");
        statusFilter.setOnAction(e -> refresh());

        tasks.getColumns().addAll(
                Ui.col("Room", TaskRow::roomNumber, 80),
                Ui.col("Task", TaskRow::taskType, 110),
                Ui.col("Status", TaskRow::status, 110),
                Ui.col("Assigned to", TaskRow::assignedTo, 170),
                Ui.col("Date", TaskRow::scheduledDate, 110),
                Ui.col("Notes", TaskRow::notes, 220));

        faults.getColumns().addAll(
                Ui.col("Room", MaintenanceRow::roomNumber, 80),
                Ui.col("Priority", MaintenanceRow::priority, 100),
                Ui.col("Status", MaintenanceRow::status, 110),
                Ui.col("Problem", MaintenanceRow::description, 380),
                Ui.col("Reported", r -> r.createdAt().toLocalDate(), 110));
        faults.setPrefHeight(220);

        HBox taskBar = Ui.toolbar(new Label("Show"), statusFilter, Ui.spacer(),
                Ui.button("Start", this::start),
                Ui.button("Mark done", this::complete, "btn-primary"));
        if (AppServices.get().auth.can(Permission.HOUSEKEEPING_MANAGE)) {
            taskBar.getChildren().addAll(Ui.button("New task", this::newTask), Ui.button("Assign", this::assign));
        }
        HBox faultBar = Ui.toolbar(Ui.spacer());
        if (AppServices.get().auth.can(Permission.MAINTENANCE_REPORT)) {
            faultBar.getChildren().add(Ui.button("Report fault", this::reportFault, "btn-danger"));
        }
        if (AppServices.get().auth.can(Permission.MAINTENANCE_MANAGE)) {
            faultBar.getChildren().add(Ui.button("Mark resolved", this::resolve));
        }

        getChildren().addAll(Ui.heading("Housekeeping"), taskBar, tasks, Ui.muted("Maintenance requests"), faultBar, faults);
        refresh();
    }

    public void refresh() {
        String status = statusFilter.getValue();
        Ui.async(() -> AppServices.get().housekeeping.tasks(status), (List<TaskRow> rows) -> tasks.getItems().setAll(rows));
        if (AppServices.get().auth.can(Permission.MAINTENANCE_REPORT)) {
            Ui.async(() -> AppServices.get().housekeeping.maintenance(true),
                    (List<MaintenanceRow> rows) -> faults.getItems().setAll(rows));
        }
    }

    private Long selectedTaskId() {
        TaskRow t = tasks.getSelectionModel().getSelectedItem();
        if (t == null) {
            Ui.info("Select a task first");
            return null;
        }
        return t.id();
    }

    private void start() {
        Long id = selectedTaskId();
        if (id != null) {
            Ui.async(() -> {
                AppServices.get().housekeeping.start(id);
                return id;
            }, x -> {
                shell.toast("Task started", false);
                refresh();
            });
        }
    }

    private void complete() {
        Long id = selectedTaskId();
        if (id != null) {
            Ui.async(() -> {
                AppServices.get().housekeeping.complete(id);
                return id;
            }, x -> {
                shell.toast("Task done. Room status updated.", false);
                refresh();
            });
        }
    }

    private void newTask() {
        Ui.async(() -> AppServices.get().rooms.list(false), (List<Room> rooms) -> {
            ComboBox<Room> room = new ComboBox<>(FXCollections.observableArrayList(rooms));
            ComboBox<HousekeepingTask.Type> type = new ComboBox<>(FXCollections.observableArrayList(HousekeepingTask.Type.values()));
            type.setValue(HousekeepingTask.Type.CLEANING);
            TextField notes = new TextField();
            GridPane g = Ui.form();
            g.addRow(0, new Label("Room"), room);
            g.addRow(1, new Label("Type"), type);
            g.addRow(2, new Label("Notes"), notes);
            Ui.dialog("New housekeeping task", g).showAndWait().filter(ok -> ok).ifPresent(ok -> {
                if (room.getValue() == null) {
                    Ui.error("Choose a room");
                    return;
                }
                long roomId = room.getValue().getId();
                Ui.async(() -> AppServices.get().housekeeping.createTask(roomId, type.getValue(), LocalDate.now(), null,
                        notes.getText()), id -> {
                    shell.toast("Task created", false);
                    refresh();
                });
            });
        });
    }

    private void assign() {
        Long taskId = selectedTaskId();
        if (taskId == null) {
            return;
        }
        Ui.async(() -> AppServices.get().staff.employees(), (List<EmployeeRow> staff) -> {
            ComboBox<EmployeeRow> who = new ComboBox<>(FXCollections.observableArrayList(staff));
            GridPane g = Ui.form();
            g.addRow(0, new Label("Staff member"), who);
            Ui.dialog("Assign task", g).showAndWait().filter(ok -> ok).ifPresent(ok -> {
                if (who.getValue() == null) {
                    return;
                }
                long employeeId = who.getValue().id();
                Ui.async(() -> {
                    AppServices.get().housekeeping.assign(taskId, employeeId);
                    return taskId;
                }, x -> {
                    shell.toast("Task assigned", false);
                    refresh();
                });
            });
        });
    }

    private void reportFault() {
        Ui.async(() -> AppServices.get().rooms.list(false), (List<Room> rooms) -> {
            ComboBox<Room> room = new ComboBox<>(FXCollections.observableArrayList(rooms));
            ComboBox<MaintenanceRequest.Priority> priority = new ComboBox<>(FXCollections.observableArrayList(MaintenanceRequest.Priority.values()));
            priority.setValue(MaintenanceRequest.Priority.MEDIUM);
            TextField description = new TextField();
            description.setPromptText("What is wrong?");
            GridPane g = Ui.form();
            g.addRow(0, new Label("Room"), room);
            g.addRow(1, new Label("Priority"), priority);
            g.addRow(2, new Label("Problem *"), description);
            g.add(Ui.muted("URGENT takes the room out of service immediately."), 1, 3);
            Ui.dialog("Report a fault", g).showAndWait().filter(ok -> ok).ifPresent(ok -> {
                if (room.getValue() == null) {
                    Ui.error("Choose a room");
                    return;
                }
                long roomId = room.getValue().getId();
                String text = description.getText();
                MaintenanceRequest.Priority p = priority.getValue();
                Ui.async(() -> AppServices.get().housekeeping.reportMaintenance(roomId, p, text), id -> {
                    shell.toast("Fault reported", false);
                    refresh();
                });
            });
        });
    }

    private void resolve() {
        MaintenanceRow row = faults.getSelectionModel().getSelectedItem();
        if (row == null) {
            Ui.info("Select a maintenance request first");
            return;
        }
        Ui.async(() -> {
            AppServices.get().housekeeping.resolveMaintenance(row.id());
            return row.id();
        }, x -> {
            shell.toast("Request resolved", false);
            refresh();
        });
    }
}
```

## src/main/java/com/hotelmanagement/ui/InventoryView.java

```java
package com.hotelmanagement.ui;

import com.hotelmanagement.repository.InventoryRepository.ItemRow;
import com.hotelmanagement.service.AppServices;
import javafx.collections.FXCollections;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

import java.math.BigDecimal;
import java.util.List;

/** Stock items with low-stock highlighting, stock in and out, and new items (FR-11). */
public final class InventoryView extends VBox {

    private final Shell shell;
    private final TableView<ItemRow> items = Ui.table();
    private final CheckBox lowOnly = new CheckBox("Low stock only");

    public InventoryView(Shell shell) {
        super(12);
        this.shell = shell;
        lowOnly.setOnAction(e -> refresh());

        items.getColumns().addAll(
                Ui.col("SKU", ItemRow::sku, 120),
                Ui.col("Item", ItemRow::name, 200),
                Ui.col("Category", ItemRow::category, 170),
                Ui.col("On hand", ItemRow::quantity, 90),
                Ui.col("Reorder at", ItemRow::reorderLevel, 90),
                Ui.col("Supplier", ItemRow::supplier, 170),
                Ui.col("Unit cost", r -> r.unitCost().format(), 100),
                Ui.col("Stock", r -> r.lowStock() ? "LOW" : "OK", 80));

        HBox bar = Ui.toolbar(lowOnly, Ui.spacer(),
                Ui.button("Add item", this::addItem, "btn-primary"),
                Ui.button("Stock in", () -> movement(true)),
                Ui.button("Stock out", () -> movement(false)));
        getChildren().addAll(Ui.heading("Inventory"), bar, items);
        refresh();
    }

    public void refresh() {
        boolean low = lowOnly.isSelected();
        Ui.async(() -> AppServices.get().inventory.items(low), (List<ItemRow> rows) -> items.getItems().setAll(rows));
    }

    private void addItem() {
        Ui.async(() -> AppServices.get().inventory.categories(), (List<String> cats) ->
                Ui.async(() -> AppServices.get().inventory.suppliers(), (List<String> suppliers) -> {
                    TextField sku = new TextField();
                    sku.setPromptText("LIN-TOW-002");
                    TextField name = new TextField();
                    ComboBox<String> category = new ComboBox<>(FXCollections.observableArrayList(cats));
                    category.setValue(cats.isEmpty() ? null : cats.get(0));
                    TextField unit = new TextField("piece");
                    TextField opening = new TextField("0");
                    TextField reorder = new TextField("10");
                    TextField cost = new TextField("0");
                    ComboBox<String> supplier = new ComboBox<>(FXCollections.observableArrayList(suppliers));
                    GridPane g = Ui.form();
                    g.addRow(0, new Label("SKU *"), sku);
                    g.addRow(1, new Label("Name *"), name);
                    g.addRow(2, new Label("Category"), category);
                    g.addRow(3, new Label("Unit"), unit);
                    g.addRow(4, new Label("Opening quantity"), opening);
                    g.addRow(5, new Label("Reorder level"), reorder);
                    g.addRow(6, new Label("Unit cost"), cost);
                    g.addRow(7, new Label("Supplier"), supplier);
                    Ui.dialog("Add inventory item", g).showAndWait().filter(ok -> ok).ifPresent(ok -> {
                        try {
                            int open = Integer.parseInt(opening.getText().trim());
                            int level = Integer.parseInt(reorder.getText().trim());
                            BigDecimal unitCost = new BigDecimal(cost.getText().trim());
                            Ui.async(() -> {
                                AppServices.get().inventory.addItem(sku.getText().trim(), name.getText(),
                                        category.getValue(), unit.getText(), open, level, unitCost, supplier.getValue());
                                return null;
                            }, x -> {
                                shell.toast("Item added", false);
                                refresh();
                            });
                        } catch (NumberFormatException e) {
                            Ui.error("Quantities must be whole numbers and cost a number");
                        }
                    });
                }));
    }

    private void movement(boolean in) {
        ItemRow row = items.getSelectionModel().getSelectedItem();
        if (row == null) {
            Ui.info("Select an item first");
            return;
        }
        TextField qty = new TextField("1");
        TextField reference = new TextField();
        reference.setPromptText(in ? "Goods received note or purchase order" : "What it was used for");
        GridPane g = Ui.form();
        g.addRow(0, new Label("Quantity"), qty);
        g.addRow(1, new Label("Reference"), reference);
        g.add(Ui.muted("On hand now: " + row.quantity()), 1, 2);
        Ui.dialog((in ? "Stock in: " : "Stock out: ") + row.name(), g).showAndWait().filter(ok -> ok).ifPresent(ok -> {
            int value;
            try {
                value = Integer.parseInt(qty.getText().trim());
            } catch (NumberFormatException e) {
                Ui.error("Quantity must be a whole number");
                return;
            }
            String ref = reference.getText();
            Ui.async(() -> {
                if (in) {
                    AppServices.get().inventory.stockIn(row.sku(), value, ref);
                } else {
                    AppServices.get().inventory.stockOut(row.sku(), value, ref);
                }
                return null;
            }, x -> {
                shell.toast((in ? "Received " : "Issued ") + value + " of " + row.name(), false);
                refresh();
            });
        });
    }
}
```

## src/main/java/com/hotelmanagement/ui/LoginScreen.java

```java
package com.hotelmanagement.ui;

import com.hotelmanagement.exception.HotelException;
import com.hotelmanagement.security.Session;
import com.hotelmanagement.service.AppServices;
import com.hotelmanagement.thread.TaskRunner;
import javafx.beans.binding.Bindings;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.control.ToggleButton;
import javafx.scene.control.TextField;
import javafx.scene.control.Tooltip;
import javafx.scene.layout.StackPane;
import javafx.scene.shape.SVGPath;
import javafx.scene.Scene;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;

/**
 * Sign-in screen (FR-01). The password check runs on a worker thread (ADR-0001). Refusals such as
 * a wrong password or a locked account appear inline; other failures use the standard dialog.
 */
public final class LoginScreen {

    private LoginScreen() {
    }

    public static void show(Stage stage) {
        Label title = new Label("Hotel Management System");
        title.getStyleClass().add("login-title");
        Label subtitle = new Label("Sign in to continue");
        subtitle.getStyleClass().add("muted");

        TextField user = new TextField();
        user.setPromptText("Username");
        PasswordField pass = new PasswordField();
        pass.setPromptText("Password");
        Label error = new Label();
        error.getStyleClass().add("status-error");
        error.setWrapText(true);

        Button login = new Button("Sign in");
        login.getStyleClass().addAll("btn", "btn-primary");
        login.setMaxWidth(Double.MAX_VALUE);
        login.setDefaultButton(true);

        Runnable attempt = () -> {
            error.setText("");
            login.setDisable(true);
            String u = user.getText();
            String p = pass.getText();
            TaskRunner.run(() -> AppServices.get().authService.login(u, p),
                    (Session session) -> {
                        pass.clear();
                        Shell shell = new Shell(stage, session);
                        Scene scene = new Scene(shell, 1280, 800);
                        scene.getStylesheets().add(LoginScreen.class.getResource("/css/app.css").toExternalForm());
                        stage.setScene(scene);
                        stage.setTitle("Hotel Management System - " + session.getUser().getFullName());
                    },
                    failure -> {
                        login.setDisable(false);
                        if (failure instanceof HotelException h) {
                            error.setText(h.userMessage());
                            pass.clear();
                            pass.requestFocus();
                        } else {
                            Ui.showFailure(failure);
                        }
                    });
        };
        login.setOnAction(e -> attempt.run());
        user.setOnAction(e -> pass.requestFocus());
        pass.setOnAction(e -> attempt.run());

        // Show/hide password: a plain text field kept in step with the password field.
        TextField passVisible = new TextField();
        passVisible.setPromptText("Password");
        passVisible.setManaged(false);
        passVisible.setVisible(false);
        passVisible.setOnAction(e -> attempt.run());
        Bindings.bindBidirectional(pass.textProperty(), passVisible.textProperty());
        pass.setStyle("-fx-padding: 6 44 6 8;");
        passVisible.setStyle("-fx-padding: 6 44 6 8;");

        SVGPath eye = new SVGPath();
        eye.setContent("M12 5C7 5 2.73 8.11 1 12c1.73 3.89 6 7 11 7s9.27-3.11 11-7c-1.73-3.89-6-7-11-7zm0 11a4 4 0 1 1 0-8 4 4 0 0 1 0 8zm0-6.4a2.4 2.4 0 1 0 0 4.8 2.4 2.4 0 0 0 0-4.8z");
        eye.getStyleClass().add("eye-icon");
        ToggleButton reveal = new ToggleButton();
        reveal.setGraphic(eye);
        reveal.getStyleClass().add("reveal-button");
        Tooltip tip = new Tooltip("Show password");
        reveal.setTooltip(tip);
        reveal.selectedProperty().addListener((o, was, show) -> {
            pass.setVisible(!show);
            pass.setManaged(!show);
            passVisible.setVisible(show);
            passVisible.setManaged(show);
            tip.setText(show ? "Hide password" : "Show password");
            (show ? passVisible : pass).requestFocus();
        });
        StackPane passRow = new StackPane(pass, passVisible, reveal);
        StackPane.setAlignment(reveal, Pos.CENTER_RIGHT);
        StackPane.setMargin(reveal, new Insets(0, 4, 0, 0));

        VBox card = new VBox(12, title, subtitle, user, passRow, login, error);
        card.setPadding(new Insets(32));
        card.setMaxWidth(380);
        card.getStyleClass().add("login-card");

        VBox root = new VBox(card);
        root.setAlignment(Pos.CENTER);
        root.getStyleClass().add("login-root");

        Scene scene = new Scene(root, 1280, 800);
        scene.getStylesheets().add(LoginScreen.class.getResource("/css/app.css").toExternalForm());
        stage.setTitle("Hotel Management System - Sign in");
        stage.setScene(scene);
        stage.show();
        user.requestFocus();
    }
}
```

## src/main/java/com/hotelmanagement/ui/ReportsView.java

```java
package com.hotelmanagement.ui;

import com.hotelmanagement.report.ReportTable;
import com.hotelmanagement.service.AppServices;
import com.hotelmanagement.service.ReportService;
import javafx.collections.FXCollections;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;
import javafx.scene.control.TableColumn;
import javafx.stage.FileChooser;

import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

import java.io.File;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;

/**
 * Reports with date filters, shown on screen and exported to CSV or PDF (FR-12).
 * Generation runs on a worker thread, so a long report does not freeze the window (ADR-0001).
 */
public final class ReportsView extends VBox {

    private final Shell shell;
    private final ComboBox<ReportService.Kind> kind = new ComboBox<>(FXCollections.observableArrayList(ReportService.Kind.values()));
    private final DatePicker from = new DatePicker(LocalDate.now().withDayOfMonth(1));
    private final DatePicker to = new DatePicker(LocalDate.now());
    private final TableView<List<String>> table = Ui.table();
    private final Label summary = new Label();
    private ReportTable current;

    public ReportsView(Shell shell) {
        super(12);
        this.shell = shell;
        kind.setValue(ReportService.Kind.REVENUE);

        HBox filters = Ui.toolbar(new Label("Report"), kind, new Label("From"), from, new Label("To"), to,
                Ui.button("Run report", this::run, "btn-primary"), Ui.spacer(),
                Ui.button("Export CSV", () -> export(false)),
                Ui.button("Export PDF", () -> export(true)));
        summary.getStyleClass().add("section-title");
        getChildren().addAll(Ui.heading("Reports"), filters, summary, table);
    }

    private void run() {
        LocalDate start = from.getValue();
        LocalDate end = to.getValue();
        ReportService.Kind k = kind.getValue();
        if (start == null || end == null) {
            Ui.info("Choose both dates");
            return;
        }
        Ui.async(() -> AppServices.get().reports.run(k, start, end), (ReportTable t) -> show(t));
    }

    private void show(ReportTable t) {
        current = t;
        table.getColumns().clear();
        for (int i = 0; i < t.headers().size(); i++) {
            final int index = i;
            TableColumn<List<String>, String> col = new TableColumn<>(t.headers().get(i));
            col.setCellValueFactory(cell -> new javafx.beans.property.SimpleStringProperty(
                    index < cell.getValue().size() ? cell.getValue().get(index) : ""));
            col.setPrefWidth(160);
            table.getColumns().add(col);
        }
        table.getItems().setAll(t.rows());
        summary.setText(t.title() + "  ·  " + t.period() + (t.total() == null ? "" : "  ·  " + t.total()));
        shell.toast(t.rows().size() + " row(s)", false);
    }

    private void export(boolean pdf) {
        if (current == null) {
            Ui.info("Run a report first");
            return;
        }
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Save report");
        chooser.setInitialFileName(current.title().replace(' ', '_') + "_" + LocalDate.now() + (pdf ? ".pdf" : ".csv"));
        chooser.getExtensionFilters().add(pdf
                ? new FileChooser.ExtensionFilter("PDF", "*.pdf")
                : new FileChooser.ExtensionFilter("CSV", "*.csv"));
        File file = chooser.showSaveDialog(getScene().getWindow());
        if (file == null) {
            return;
        }
        Path target = file.toPath();
        ReportTable snapshot = current;
        Ui.async(() -> {
            if (pdf) {
                AppServices.get().reports.exportPdf(snapshot, target, "Hotel");
            } else {
                AppServices.get().reports.exportCsv(snapshot, target);
            }
            return target;
        }, p -> shell.toast("Saved " + p, false));
    }
}
```

## src/main/java/com/hotelmanagement/ui/ReservationsView.java

```java
package com.hotelmanagement.ui;

import com.hotelmanagement.model.Permission;
import com.hotelmanagement.model.billing.Invoice;
import com.hotelmanagement.model.operations.Guest;
import com.hotelmanagement.model.operations.Reservation;
import com.hotelmanagement.model.operations.ReservationStatus;
import com.hotelmanagement.model.room.Room;
import com.hotelmanagement.model.room.RoomCategory;
import com.hotelmanagement.model.value.DateRange;
import com.hotelmanagement.repository.ReservationRepository;
import com.hotelmanagement.service.AppServices;
import com.hotelmanagement.service.ReservationService.BookingRequest;
import javafx.collections.FXCollections;
import javafx.scene.control.ComboBox;
import javafx.scene.control.DatePicker;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.SelectionMode;
import javafx.scene.control.Spinner;
import javafx.scene.control.TableView;
import javafx.scene.control.TextArea;
import javafx.scene.control.TextField;
import javafx.scene.control.TextInputDialog;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * Availability search, booking, and the stay lifecycle: check-in, check-out, cancellation and date changes.
 * Booking goes through ReservationService, which locks rooms and rejects overlaps (ADR-0002).
 */
public final class ReservationsView extends VBox {

    private final Shell shell;
    private final DatePicker arrive = new DatePicker(LocalDate.now());
    private final DatePicker depart = new DatePicker(LocalDate.now().plusDays(1));
    private final ComboBox<RoomCategory> category = new ComboBox<>(FXCollections.observableArrayList(RoomCategory.values()));
    private final Spinner<Integer> guests = new Spinner<>(1, 10, 2);
    private final TableView<Room> available = Ui.table();
    private final TableView<ReservationRepository.Summary> reservations = Ui.table();
    private final TextField search = Ui.search("Confirmation or guest name");
    private final ComboBox<ReservationStatus> statusFilter = new ComboBox<>();

    public ReservationsView(Shell shell) {
        super(12);
        this.shell = shell;
        category.setPromptText("Any category");
        statusFilter.getItems().setAll(ReservationStatus.values());
        statusFilter.setPromptText("All statuses");
        statusFilter.setOnAction(e -> refresh());
        search.setOnAction(e -> refresh());

        available.getColumns().addAll(
                Ui.col("Room", Room::getRoomNumber, 80),
                Ui.col("Category", r -> r.getCategory().getDisplayName(), 140),
                Ui.col("Guests", Room::getCapacity, 70),
                Ui.col("Price / night", r -> r.getPricePerNight().format(), 110));
        available.getSelectionModel().setSelectionMode(SelectionMode.MULTIPLE);
        available.setPrefHeight(180);

        reservations.getColumns().addAll(
                Ui.col("Confirmation", ReservationRepository.Summary::confirmationNumber, 170),
                Ui.col("Guest", ReservationRepository.Summary::guestName, 180),
                Ui.col("Rooms", ReservationRepository.Summary::rooms, 110),
                Ui.col("Check-in", ReservationRepository.Summary::checkIn, 100),
                Ui.col("Check-out", ReservationRepository.Summary::checkOut, 100),
                Ui.col("Status", ReservationRepository.Summary::status, 110));

        HBox search1 = Ui.toolbar(new Label("Arrive"), arrive, new Label("Depart"), depart,
                category, new Label("Guests"), guests, Ui.button("Find rooms", this::findRooms, "btn-primary"));
        HBox book = Ui.toolbar(Ui.button("Book selected rooms", this::book, "btn-primary"), Ui.spacer());
        HBox actions = Ui.toolbar(search, statusFilter, Ui.button("Search", this::refresh), Ui.spacer());
        if (AppServices.get().auth.can(Permission.RESERVATION_MANAGE)) {
            actions.getChildren().addAll(Ui.button("Check in", this::checkIn),
                    Ui.button("Check out", this::checkOut),
                    Ui.button("Change dates", this::changeDates),
                    Ui.button("Cancel booking", this::cancel, "btn-danger"));
        }
        getChildren().addAll(Ui.heading("Reservations"), search1, available, book,
                Ui.muted("Existing bookings"), actions, reservations);
        refresh();
    }

    public void refresh() {
        String text = search.getText();
        ReservationStatus status = statusFilter.getValue();
        Ui.async(() -> AppServices.get().reservations.list(status, text),
                (List<ReservationRepository.Summary> list) -> reservations.getItems().setAll(list));
    }

    private void findRooms() {
        LocalDate in = arrive.getValue();
        LocalDate out = depart.getValue();
        if (in == null || out == null) {
            Ui.info("Choose arrival and departure dates");
            return;
        }
        int party = guests.getValue();
        RoomCategory cat = category.getValue();
        Ui.async(() -> AppServices.get().rooms.searchAvailable(new DateRange(in, out), cat, party),
                (List<Room> rooms) -> {
                    available.getItems().setAll(rooms);
                    if (rooms.isEmpty()) {
                        shell.toast("No rooms are free for those dates", true);
                    } else {
                        shell.toast(rooms.size() + " room(s) free. Select rooms and click Book.", false);
                    }
                });
    }

    private void book() {
        List<Room> chosen = List.copyOf(available.getSelectionModel().getSelectedItems());
        if (chosen.isEmpty()) {
            Ui.info("Select one or more rooms from the list above");
            return;
        }
        LocalDate in = arrive.getValue();
        LocalDate out = depart.getValue();
        int party = guests.getValue();
        DateRange stay;
        try {
            stay = new DateRange(in, out);
        } catch (com.hotelmanagement.exception.ValidationException e) {
            Ui.error(e.getMessage());
            return;
        }

        ComboBox<Guest> guest = new ComboBox<>();
        guest.setPrefWidth(340);
        TextField guestSearch = Ui.search("Find guest by name, phone or ID");
        guestSearch.setPrefWidth(340);
        Ui.async(() -> AppServices.get().guests.search(""), (List<Guest> list) -> guest.getItems().setAll(list));
        guestSearch.setOnAction(e -> Ui.async(() -> AppServices.get().guests.search(guestSearch.getText()),
                (List<Guest> list) -> guest.getItems().setAll(list)));

        ComboBox<Reservation.DiscountType> discountType = new ComboBox<>(FXCollections.observableArrayList(Reservation.DiscountType.values()));
        discountType.setValue(Reservation.DiscountType.NONE);
        TextField discountValue = new TextField("0");
        TextArea requests = new TextArea();
        requests.setPrefRowCount(2);

        GridPane g = Ui.form();
        g.addRow(0, new Label("Guest"), guest);
        g.addRow(1, new Label("Find guest"), guestSearch);
        g.addRow(2, new Label("Discount"), discountType);
        g.addRow(3, new Label("Discount value"), discountValue);
        g.addRow(4, new Label("Special requests"), requests);
        g.add(Ui.muted(chosen.size() + " room(s), " + in + " to " + out + ". The rate is locked when you confirm."), 1, 5);

        Dialog<Boolean> dialog = Ui.dialog("Confirm booking", g);
        dialog.showAndWait().filter(ok -> ok).ifPresent(ok -> {
            Guest selected = guest.getValue();
            if (selected == null) {
                Ui.error("Choose a guest. Register the guest first if needed.");
                return;
            }
            BigDecimal discount;
            try {
                discount = new BigDecimal(discountValue.getText().trim());
            } catch (NumberFormatException e) {
                Ui.error("Discount must be a number");
                return;
            }
            List<Long> ids = chosen.stream().map(Room::getId).toList();
            BookingRequest req = new BookingRequest(selected.getId(), stay, ids, party, 0,
                    discountType.getValue(), discount, requests.getText());
            Ui.async(() -> AppServices.get().reservations.book(req), r -> {
                shell.toast("Booked. Confirmation " + r.getConfirmationNumber(), false);
                available.getItems().clear();
                refresh();
            });
        });
    }

    private Optional<Long> selectedId() {
        ReservationRepository.Summary s = reservations.getSelectionModel().getSelectedItem();
        if (s == null) {
            Ui.info("Select a booking in the list first");
            return Optional.empty();
        }
        return Optional.of(s.id());
    }

    private void checkIn() {
        selectedId().ifPresent(id -> Ui.async(() -> {
            AppServices.get().frontDesk.checkIn(id);
            return id;
        }, x -> {
            shell.toast("Guest checked in. Rooms are now occupied.", false);
            refresh();
        }));
    }

    private void checkOut() {
        selectedId().ifPresent(id -> {
            if (!Ui.confirm("Check out this guest? Rooms will move to cleaning and the bill will be finalised.")) {
                return;
            }
            Ui.async(() -> AppServices.get().frontDesk.checkOut(id), (Invoice inv) -> {
                String msg = inv.balanceDue().isZero()
                        ? "Checked out. Bill " + inv.getInvoiceNumber() + " is settled."
                        : "Checked out. Bill " + inv.getInvoiceNumber() + " has a balance of " + inv.balanceDue().format()
                        + ". Collect it under Billing.";
                shell.toast(msg, false);
                refresh();
            });
        });
    }

    private void changeDates() {
        selectedId().ifPresent(id -> {
            DatePicker newIn = new DatePicker(LocalDate.now());
            DatePicker newOut = new DatePicker(LocalDate.now().plusDays(1));
            GridPane g = Ui.form();
            g.addRow(0, new Label("New check-in"), newIn);
            g.addRow(1, new Label("New check-out"), newOut);
            Ui.dialog("Change dates", g).showAndWait().filter(ok -> ok).ifPresent(ok -> Ui.async(() -> {
                AppServices.get().reservations.changeDates(id, new DateRange(newIn.getValue(), newOut.getValue()));
                return id;
            }, x -> {
                shell.toast("Dates changed", false);
                refresh();
            }));
        });
    }

    private void cancel() {
        selectedId().ifPresent(id -> {
            TextInputDialog why = new TextInputDialog();
            why.setTitle("Cancel booking");
            why.setHeaderText("Reason for cancelling (required)");
            why.setContentText("Reason:");
            why.showAndWait().map(String::trim).filter(s -> !s.isEmpty()).ifPresent(reason ->
                    Ui.async(() -> {
                        AppServices.get().reservations.cancel(id, reason);
                        return id;
                    }, x -> {
                        shell.toast("Booking cancelled", false);
                        refresh();
                    }));
        });
    }
}
```

## src/main/java/com/hotelmanagement/ui/RestaurantView.java

```java
package com.hotelmanagement.ui;

import com.hotelmanagement.model.Permission;
import com.hotelmanagement.model.billing.Invoice;
import com.hotelmanagement.model.operations.RestaurantOrder;
import com.hotelmanagement.model.room.Room;
import com.hotelmanagement.repository.RestaurantRepository.MenuRow;
import com.hotelmanagement.repository.RestaurantRepository.OrderRow;
import com.hotelmanagement.service.AppServices;
import javafx.scene.control.Label;
import javafx.scene.control.Spinner;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.control.ComboBox;
import javafx.collections.FXCollections;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Menu, restaurant orders, and posting served orders to guest bills (FR-09). */
public final class RestaurantView extends VBox {

    private final Shell shell;
    private final TableView<MenuRow> menu = Ui.table();
    private final TableView<OrderRow> orders = Ui.table();

    public RestaurantView(Shell shell) {
        super(12);
        this.shell = shell;

        menu.getColumns().addAll(
                Ui.col("Category", MenuRow::category, 140),
                Ui.col("Item", MenuRow::name, 200),
                Ui.col("Price", m -> m.price().format(), 110),
                Ui.col("Available", m -> m.available() ? "Yes" : "No", 90));
        menu.setPrefHeight(230);

        orders.getColumns().addAll(
                Ui.col("Order", OrderRow::orderNumber, 170),
                Ui.col("Location", OrderRow::location, 140),
                Ui.col("Status", OrderRow::status, 110),
                Ui.col("Total", o -> o.total().format(), 110),
                Ui.col("On bill", o -> o.posted() ? "Yes" : "No", 80),
                Ui.col("Placed", o -> o.placedAt().toLocalTime().withNano(0), 90));

        HBox menuBar = Ui.toolbar(Ui.spacer());
        if (AppServices.get().auth.can(Permission.MENU_MANAGE)) {
            menuBar.getChildren().addAll(Ui.button("Toggle availability", this::toggleAvailability));
        }
        HBox orderBar = Ui.toolbar(Ui.button("New order", this::newOrder, "btn-primary"),
                Ui.button("Mark preparing", () -> advance(RestaurantOrder.Status.PREPARING)),
                Ui.button("Mark served", () -> advance(RestaurantOrder.Status.SERVED)),
                Ui.button("Cancel order", () -> advance(RestaurantOrder.Status.CANCELLED), "btn-danger"),
                Ui.spacer());
        if (AppServices.get().auth.can(Permission.INVOICE_MANAGE)) {
            orderBar.getChildren().add(Ui.button("Post to bill", this::postToBill));
        }

        getChildren().addAll(Ui.heading("Restaurant"), Ui.muted("Menu"), menuBar, menu,
                Ui.muted("Orders"), orderBar, orders);
        refresh();
    }

    public void refresh() {
        Ui.async(() -> AppServices.get().restaurant.menu(false), (List<MenuRow> rows) -> menu.getItems().setAll(rows));
        Ui.async(() -> AppServices.get().restaurant.orders(null), (List<OrderRow> rows) -> orders.getItems().setAll(rows));
    }

    private void toggleAvailability() {
        MenuRow m = menu.getSelectionModel().getSelectedItem();
        if (m == null) {
            Ui.info("Select a menu item first");
            return;
        }
        Ui.async(() -> {
            AppServices.get().restaurant.setAvailability(m.id(), !m.available());
            return m.id();
        }, x -> {
            shell.toast(m.name() + (m.available() ? " is now unavailable" : " is now available"), false);
            refresh();
        });
    }

    private void newOrder() {
        Ui.async(() -> AppServices.get().restaurant.menu(true), (List<MenuRow> items) -> Ui.async(
                () -> AppServices.get().rooms.list(false), (List<Room> rooms) -> {
                    ComboBox<Room> room = new ComboBox<>(FXCollections.observableArrayList(rooms));
                    room.setPromptText("Room service (optional)");
                    TextField table = new TextField();
                    table.setPromptText("Or table, for example T-04");
                    GridPane g = Ui.form();
                    g.addRow(0, new Label("Room"), room);
                    g.addRow(1, new Label("Table"), table);
                    Map<MenuRow, Spinner<Integer>> qty = new HashMap<>();
                    int row = 2;
                    for (MenuRow item : items) {
                        Spinner<Integer> s = new Spinner<>(0, 20, 0);
                        s.setPrefWidth(90);
                        qty.put(item, s);
                        g.addRow(row++, new Label(item.name() + "  (" + item.price().format() + ")"), s);
                    }
                    Ui.dialog("New restaurant order", g).showAndWait().filter(ok -> ok).ifPresent(ok -> {
                        Map<Long, Integer> chosen = new HashMap<>();
                        qty.forEach((item, spinner) -> {
                            if (spinner.getValue() != null && spinner.getValue() > 0) {
                                chosen.put(item.id(), spinner.getValue());
                            }
                        });
                        Long roomId = room.getValue() == null ? null : room.getValue().getId();
                        String tableLabel = table.getText().isBlank() ? null : table.getText().trim();
                        Ui.async(() -> AppServices.get().restaurant.placeOrder(roomId, tableLabel, chosen), number -> {
                            shell.toast("Order " + number + " placed", false);
                            refresh();
                        });
                    });
                }));
    }

    private void advance(RestaurantOrder.Status next) {
        OrderRow o = orders.getSelectionModel().getSelectedItem();
        if (o == null) {
            Ui.info("Select an order first");
            return;
        }
        Ui.async(() -> {
            AppServices.get().restaurant.advance(o.id(), next);
            return o.id();
        }, x -> {
            shell.toast("Order " + o.orderNumber() + " is " + next.name().toLowerCase(), false);
            refresh();
        });
    }

    private void postToBill() {
        OrderRow o = orders.getSelectionModel().getSelectedItem();
        if (o == null) {
            Ui.info("Select an order first");
            return;
        }
        Ui.async(() -> AppServices.get().restaurant.postToBill(o.id()), (Invoice inv) -> {
            shell.toast("Posted to bill " + inv.getInvoiceNumber(), false);
            refresh();
        });
    }
}
```

## src/main/java/com/hotelmanagement/ui/RoomsView.java

```java
package com.hotelmanagement.ui;

import com.hotelmanagement.model.Permission;
import com.hotelmanagement.model.room.Room;
import com.hotelmanagement.model.room.RoomCategory;
import com.hotelmanagement.model.room.RoomStatus;
import com.hotelmanagement.service.AppServices;
import javafx.collections.FXCollections;
import javafx.scene.control.CheckBox;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.Spinner;
import javafx.scene.control.SpinnerValueFactory;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.stage.FileChooser;

import java.io.File;
import java.math.BigDecimal;
import java.nio.file.Path;
import java.util.List;

/** Room catalogue: add, edit, amenities, photos, deactivate, and status changes (FR-03). */
public final class RoomsView extends VBox {

    private final Shell shell;
    private final TableView<Room> table = Ui.table();
    private final TextField search = Ui.search("Search room number or category");
    private List<Room> all = List.of();

    public RoomsView(Shell shell) {
        super(12);
        this.shell = shell;
        boolean canManage = AppServices.get().auth.can(Permission.ROOM_MANAGE);
        boolean canStatus = AppServices.get().auth.can(Permission.ROOM_STATUS_UPDATE);

        table.getColumns().addAll(
                Ui.col("Room", Room::getRoomNumber, 80),
                Ui.col("Floor", Room::getFloor, 60),
                Ui.col("Category", r -> r.getCategory().getDisplayName(), 130),
                Ui.col("Beds", Room::getBedConfiguration, 130),
                Ui.col("Guests", Room::getCapacity, 70),
                Ui.col("Price / night", r -> r.getPricePerNight().format(), 110),
                Ui.col("Status", Room::getStatus, 110),
                Ui.col("Amenities", r -> String.join(", ", r.getAmenities()), 260),
                Ui.col("Active", r -> r.isActive() ? "Yes" : "No", 70));

        search.textProperty().addListener((o, a, b) -> applyFilter());

        HBox bar = Ui.toolbar(search, Ui.spacer());
        if (canManage) {
            bar.getChildren().addAll(Ui.button("Add room", this::addRoom, "btn-primary"),
                    Ui.button("Edit selected", this::editRoom),
                    Ui.button("Add photo", this::addPhoto),
                    Ui.button("View photos", this::viewPhotos));
        } else {
            bar.getChildren().add(Ui.button("View photos", this::viewPhotos));
        }
        if (canStatus) {
            bar.getChildren().add(Ui.button("Change status", this::changeStatus));
        }
        getChildren().addAll(Ui.heading("Rooms"), bar, table);
        refresh();
    }

    public void refresh() {
        Ui.async(() -> AppServices.get().rooms.list(true), rooms -> {
            all = rooms;
            applyFilter();
        });
    }

    private void applyFilter() {
        String q = search.getText() == null ? "" : search.getText().trim().toLowerCase();
        table.getItems().setAll(all.stream()
                .filter(r -> q.isEmpty() || r.getRoomNumber().contains(q)
                        || r.getCategory().getDisplayName().toLowerCase().contains(q))
                .toList());
    }

    private Room selectedRoom() {
        Room room = table.getSelectionModel().getSelectedItem();
        if (room == null) {
            Ui.info("Select a room first");
        }
        return room;
    }

    private static String amenityText(List<String> names) {
        return String.join(", ", names);
    }

    private void addRoom() {
        GridPane g = Ui.form();
        TextField number = new TextField();
        ComboBox<RoomCategory> category = new ComboBox<>(FXCollections.observableArrayList(RoomCategory.values()));
        category.getSelectionModel().select(RoomCategory.STANDARD);
        Spinner<Integer> floor = new Spinner<>(0, 60, 1);
        Spinner<Integer> capacity = new Spinner<>(1, 10, 2);
        TextField price = new TextField("3500");
        TextField beds = new TextField();
        beds.setPromptText("Leave empty for the category default");
        TextField description = new TextField();
        TextField amenities = new TextField();
        amenities.setPromptText("Comma separated, for example: Wi-Fi, Mini bar, Balcony");
        int row = 0;
        g.addRow(row++, new Label("Room number"), number);
        g.addRow(row++, new Label("Category"), category);
        g.addRow(row++, new Label("Floor"), floor);
        g.addRow(row++, new Label("Guests"), capacity);
        g.addRow(row++, new Label("Price per night"), price);
        g.addRow(row++, new Label("Beds"), beds);
        g.addRow(row++, new Label("Amenities"), amenities);
        g.addRow(row, new Label("Description"), description);

        Ui.dialog("Add room", g).showAndWait().filter(ok -> ok).ifPresent(ok -> {
            String num = number.getText().trim();
            BigDecimal p;
            try {
                p = new BigDecimal(price.getText().trim());
            } catch (NumberFormatException e) {
                Ui.error("Price must be a number");
                return;
            }
            int fl = floor.getValue();
            int cap = capacity.getValue();
            RoomCategory cat = category.getValue();
            List<String> names = List.of(amenities.getText().split(","));
            Ui.async(() -> AppServices.get().rooms.add(num, cat, fl, p, cap, beds.getText(), description.getText(), names),
                    r -> {
                        shell.toast("Room " + r.getRoomNumber() + " added", false);
                        refresh();
                    });
        });
    }

    private void editRoom() {
        Room room = selectedRoom();
        if (room == null) {
            return;
        }
        GridPane g = Ui.form();
        TextField price = new TextField(room.getPricePerNight().toBigDecimal().toPlainString());
        Spinner<Integer> capacity = new Spinner<>(new SpinnerValueFactory.IntegerSpinnerValueFactory(1, 10, room.getCapacity()));
        TextField beds = new TextField(room.getBedConfiguration());
        TextField description = new TextField(room.getDescription() == null ? "" : room.getDescription());
        TextField amenities = new TextField(amenityText(room.getAmenities()));
        amenities.setPromptText("Comma separated, for example: Wi-Fi, Mini bar, Balcony");
        CheckBox active = new CheckBox("Room is in use (uncheck to deactivate)");
        active.setSelected(room.isActive());
        g.addRow(0, new Label("Price per night"), price);
        g.addRow(1, new Label("Guests"), capacity);
        g.addRow(2, new Label("Beds"), beds);
        g.addRow(3, new Label("Description"), description);
        g.addRow(4, new Label("Amenities"), amenities);
        g.add(active, 1, 5);

        Ui.dialog("Edit room " + room.getRoomNumber(), g).showAndWait().filter(ok -> ok).ifPresent(ok -> {
            BigDecimal p;
            try {
                p = new BigDecimal(price.getText().trim());
            } catch (NumberFormatException e) {
                Ui.error("Price must be a number");
                return;
            }
            List<String> names = List.of(amenities.getText().split(","));
            Ui.async(() -> {
                AppServices.get().rooms.update(room.getId(), p, capacity.getValue(), beds.getText(),
                        description.getText(), active.isSelected(), names);
                return null;
            }, r -> {
                shell.toast("Room " + room.getRoomNumber() + " saved", false);
                refresh();
            });
        });
    }

    private void addPhoto() {
        Room room = selectedRoom();
        if (room == null) {
            return;
        }
        FileChooser chooser = new FileChooser();
        chooser.setTitle("Choose a photo for room " + room.getRoomNumber());
        chooser.getExtensionFilters().add(new FileChooser.ExtensionFilter("Photos", "*.jpg", "*.jpeg", "*.png"));
        File file = chooser.showOpenDialog(getScene().getWindow());
        if (file == null) {
            return;
        }
        Path source = file.toPath();
        Ui.async(() -> AppServices.get().rooms.addPhoto(room.getId(), source, file.getName()), p -> {
            shell.toast("Photo added to room " + room.getRoomNumber(), false);
        });
    }

    private void viewPhotos() {
        Room room = selectedRoom();
        if (room == null) {
            return;
        }
        Ui.async(() -> AppServices.get().rooms.photos(room.getId()), (List<Path> photos) -> {
            if (photos.isEmpty()) {
                Ui.info("Room " + room.getRoomNumber() + " has no photos yet");
                return;
            }
            Path first = photos.get(0);
            try {
                java.awt.Desktop.getDesktop().open(first.toFile());
                shell.toast(photos.size() + " photo(s) for room " + room.getRoomNumber()
                        + ". Opened the first one.", false);
            } catch (Exception e) {
                Ui.info("Photos saved at: " + first.toAbsolutePath());
            }
        });
    }

    private void changeStatus() {
        Room room = selectedRoom();
        if (room == null) {
            return;
        }
        ComboBox<RoomStatus> status = new ComboBox<>(FXCollections.observableArrayList(RoomStatus.values()));
        status.setValue(room.getStatus());
        GridPane g = Ui.form();
        g.addRow(0, new Label("New status"), status);
        g.addRow(1, Ui.muted("Current: " + room.getStatus() + ". Allowed next: " + room.getStatus().allowedTransitions()));
        Ui.dialog("Change status of room " + room.getRoomNumber(), g).showAndWait().filter(ok -> ok).ifPresent(ok -> {
            RoomStatus next = status.getValue();
            if (next == null || next == room.getStatus()) {
                return;
            }
            Ui.async(() -> {
                AppServices.get().rooms.changeStatus(room.getId(), next);
                return null;
            }, r -> {
                shell.toast("Room " + room.getRoomNumber() + " is now " + next, false);
                refresh();
            });
        });
    }
}
```

## src/main/java/com/hotelmanagement/ui/Shell.java

```java
package com.hotelmanagement.ui;

import com.hotelmanagement.model.Permission;
import com.hotelmanagement.security.Session;
import com.hotelmanagement.service.AppServices;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Node;
import javafx.scene.control.Button;
import javafx.scene.control.Label;
import javafx.scene.layout.BorderPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.StackPane;
import javafx.scene.layout.VBox;
import javafx.stage.Stage;
import javafx.util.Duration;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * Main window after sign-in: sidebar navigation, top bar, content area and toast messages.
 * Navigation items are shown only when the signed-in user holds one of their permissions.
 * The idle timer signs the user out after the configured inactivity period (FR-01).
 */
public final class Shell extends BorderPane {

    /** One sidebar entry: label, any-of permissions, and the screen it opens. */
    private record Nav(String label, List<Permission> anyOf, Function<Shell, Node> factory) {
    }

    private static final List<Nav> NAV = List.of(
            new Nav("Dashboard", List.of(Permission.DASHBOARD_VIEW), DashboardView::new),
            new Nav("Rooms", List.of(Permission.ROOM_VIEW), RoomsView::new),
            new Nav("Guests", List.of(Permission.GUEST_VIEW), GuestsView::new),
            new Nav("Reservations", List.of(Permission.RESERVATION_VIEW), ReservationsView::new),
            new Nav("Billing", List.of(Permission.INVOICE_VIEW), BillingView::new),
            new Nav("Housekeeping", List.of(Permission.HOUSEKEEPING_OWN, Permission.MAINTENANCE_REPORT,
                    Permission.HOUSEKEEPING_MANAGE), HousekeepingView::new),
            new Nav("Restaurant", List.of(Permission.RESTAURANT_ORDER), RestaurantView::new),
            new Nav("Staff", List.of(Permission.STAFF_MANAGE), StaffView::new),
            new Nav("Inventory", List.of(Permission.INVENTORY_MANAGE), InventoryView::new),
            new Nav("Reports", List.of(Permission.REPORT_VIEW), ReportsView::new),
            new Nav("Administration", List.of(Permission.USER_MANAGE, Permission.SETTINGS_VIEW, Permission.AUDIT_VIEW),
                    AdminView::new));

    private final Stage stage;
    private final Session session;
    private final StackPane content = new StackPane();
    private final Label toast = new Label();
    private final Label clock = new Label();
    private final Button themeButton = Ui.button("Dark mode", this::toggleTheme, "btn-ghost");
    private final List<Button> navButtons = new ArrayList<>();
    private Timeline idleWatch;

    public Shell(Stage stage, Session session) {
        this.stage = stage;
        this.session = session;
        getStyleClass().add("shell");
        setTop(buildTopBar());
        setLeft(buildSidebar());
        setCenter(content);
        setBottom(buildToastBar());
        content.setPadding(new Insets(20));
        startClock();
        startIdleWatch();
        openFirstAllowed();
    }

    public Session getSession() {
        return session;
    }

    /** Opens a screen in the content area. */
    public void open(Node view) {
        content.getChildren().setAll(view);
    }

    /** Shows a short message at the bottom of the window. Errors are shown in red. */
    public void toast(String message, boolean error) {
        toast.setText(message);
        toast.getStyleClass().setAll("toast", error ? "toast-error" : "toast-ok");
    }

    public void signOut() {
        if (idleWatch != null) {
            idleWatch.stop();
        }
        AppServices.get().authService.logout();
        LoginScreen.show(stage);
    }

    /** Switches between the light and dark stylesheets for this window. */
    private void toggleTheme() {
        var scene = getScene();
        if (scene == null) {
            return;
        }
        String dark = Shell.class.getResource("/css/dark.css").toExternalForm();
        if (scene.getStylesheets().contains(dark)) {
            scene.getStylesheets().remove(dark);
            themeButton.setText("Dark mode");
        } else {
            scene.getStylesheets().add(dark);
            themeButton.setText("Light mode");
        }
    }

    private HBox buildTopBar() {
        Label title = new Label("Hotel Management System");
        title.getStyleClass().add("brand");
        Label user = new Label(session.getUser().getFullName() + "  ·  " + session.getUser().getRole().getDisplayName());
        user.getStyleClass().add("user-label");
        Button logout = Ui.button("Sign out", this::signOut, "btn-ghost");
        HBox bar = new HBox(16, title, Ui.spacer(), clock, themeButton, user, logout);
        bar.setAlignment(Pos.CENTER_LEFT);
        bar.setPadding(new Insets(12, 20, 12, 20));
        bar.getStyleClass().add("top-bar");
        return bar;
    }

    private VBox buildSidebar() {
        VBox nav = new VBox(4);
        nav.setPadding(new Insets(16, 12, 16, 12));
        nav.getStyleClass().add("sidebar");
        for (Nav item : NAV) {
            if (item.anyOf().stream().noneMatch(p -> session.getUser().hasPermission(p))) {
                continue;
            }
            Button b = new Button(item.label());
            b.setMaxWidth(Double.MAX_VALUE);
            b.getStyleClass().addAll("btn", "nav-button");
            b.setOnAction(e -> {
                selectNav(b);
                open(item.factory().apply(this));
                AppServices.get().authService.touch();
            });
            navButtons.add(b);
            nav.getChildren().add(b);
        }
        return nav;
    }

    private void selectNav(Button selected) {
        for (Button b : navButtons) {
            b.getStyleClass().remove("nav-active");
        }
        selected.getStyleClass().add("nav-active");
    }

    private HBox buildToastBar() {
        toast.getStyleClass().add("toast");
        HBox bar = new HBox(toast);
        bar.setPadding(new Insets(8, 20, 8, 20));
        bar.getStyleClass().add("status-bar");
        return bar;
    }

    private void openFirstAllowed() {
        if (!navButtons.isEmpty()) {
            navButtons.get(0).fire();
        } else {
            open(Ui.muted("Your role has no screens yet. Ask the administrator."));
        }
    }

    private void startClock() {
        DateTimeFormatter fmt = DateTimeFormatter.ofPattern("EEE d MMM, HH:mm");
        clock.setText(LocalDateTime.now().format(fmt));
        Timeline t = new Timeline(new KeyFrame(Duration.seconds(30),
                e -> clock.setText(LocalDateTime.now().format(fmt))));
        t.setCycleCount(Timeline.INDEFINITE);
        t.play();
    }

    /** Checks every 30 seconds whether the session has been idle for too long. */
    private void startIdleWatch() {
        idleWatch = new Timeline(new KeyFrame(Duration.seconds(30), e -> {
            int minutes = sessionMinutes();
            if (AppServices.get().authService.isSessionExpired(minutes)) {
                toast("Signed out after " + minutes + " minutes of inactivity", true);
                signOut();
            }
        }));
        idleWatch.setCycleCount(Timeline.INDEFINITE);
        idleWatch.play();
        setOnMouseMoved(e -> AppServices.get().authService.touch());
        setOnKeyPressed(e -> AppServices.get().authService.touch());
    }

    /** Idle timeout in minutes. Matches the auth.session_minutes default in 02_reference_data.sql. */
    private int sessionMinutes() {
        return 30;
    }
}
```

## src/main/java/com/hotelmanagement/ui/StaffView.java

```java
package com.hotelmanagement.ui;

import com.hotelmanagement.repository.StaffRepository.EmployeeRow;
import com.hotelmanagement.repository.StaffRepository.LeaveRow;
import com.hotelmanagement.service.AppServices;
import javafx.collections.FXCollections;
import javafx.scene.control.ComboBox;
import javafx.scene.control.Label;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Employees, attendance, leave decisions and performance records (FR-10). */
public final class StaffView extends VBox {

    private final Shell shell;
    private final TableView<EmployeeRow> staff = Ui.table();
    private final TableView<LeaveRow> leaves = Ui.table();

    public StaffView(Shell shell) {
        super(12);
        this.shell = shell;

        staff.getColumns().addAll(
                Ui.col("Name", EmployeeRow::name, 200),
                Ui.col("Department", EmployeeRow::department, 160),
                Ui.col("Designation", EmployeeRow::designation, 180),
                Ui.col("Salary / month", r -> r.salary() == null ? "Restricted" : r.salary().format(), 130),
                Ui.col("Joined", EmployeeRow::joinedOn, 110),
                Ui.col("Status", EmployeeRow::status, 100));
        staff.setPrefHeight(260);

        leaves.getColumns().addAll(
                Ui.col("Employee", LeaveRow::employee, 200),
                Ui.col("Type", LeaveRow::type, 100),
                Ui.col("From", LeaveRow::start, 110),
                Ui.col("To", LeaveRow::end, 110),
                Ui.col("Status", LeaveRow::status, 110),
                Ui.col("Reason", LeaveRow::reason, 240));

        HBox staffBar = Ui.toolbar(Ui.spacer(),
                Ui.button("Add employee", this::addEmployee, "btn-primary"),
                Ui.button("Mark today's attendance", this::attendance),
                Ui.button("Request leave", this::requestLeave),
                Ui.button("Record performance", this::performance));
        HBox leaveBar = Ui.toolbar(Ui.spacer(),
                Ui.button("Approve leave", () -> decide(true)),
                Ui.button("Reject leave", () -> decide(false), "btn-danger"));

        getChildren().addAll(Ui.heading("Staff"), staffBar, staff, Ui.muted("Leave requests"), leaveBar, leaves);
        refresh();
    }

    public void refresh() {
        Ui.async(() -> AppServices.get().staff.employees(), (List<EmployeeRow> rows) -> staff.getItems().setAll(rows));
        Ui.async(() -> AppServices.get().staff.leaves(null), (List<LeaveRow> rows) -> leaves.getItems().setAll(rows));
    }

    private void addEmployee() {
        Ui.async(() -> AppServices.get().staff.departments(), (List<String> depts) -> {
            TextField name = new TextField();
            TextField designation = new TextField();
            ComboBox<String> dept = new ComboBox<>(FXCollections.observableArrayList(depts));
            dept.setValue(depts.isEmpty() ? null : depts.get(0));
            TextField salary = new TextField("0");
            GridPane g = Ui.form();
            g.addRow(0, new Label("Full name *"), name);
            g.addRow(1, new Label("Designation *"), designation);
            g.addRow(2, new Label("Department"), dept);
            g.addRow(3, new Label("Monthly salary"), salary);
            Ui.dialog("Add employee", g).showAndWait().filter(ok -> ok).ifPresent(ok -> {
                BigDecimal amount;
                try {
                    amount = new BigDecimal(salary.getText().trim());
                } catch (NumberFormatException e) {
                    Ui.error("Salary must be a number");
                    return;
                }
                Ui.async(() -> AppServices.get().staff.addEmployee(name.getText(), designation.getText(),
                        dept.getValue(), amount, LocalDate.now()), id -> {
                    shell.toast("Employee added", false);
                    refresh();
                });
            });
        });
    }

    private void attendance() {
        EmployeeRow e = staff.getSelectionModel().getSelectedItem();
        if (e == null) {
            Ui.info("Select an employee first");
            return;
        }
        ComboBox<String> status = new ComboBox<>(FXCollections.observableArrayList("PRESENT", "LATE", "ABSENT", "ON_LEAVE"));
        status.setValue("PRESENT");
        GridPane g = Ui.form();
        g.addRow(0, new Label("Status for today"), status);
        Ui.dialog("Attendance: " + e.name(), g).showAndWait().filter(ok -> ok).ifPresent(ok -> {
            String value = status.getValue();
            Ui.async(() -> {
                AppServices.get().staff.markAttendance(e.id(), value);
                return value;
            }, v -> shell.toast(e.name() + " marked " + v, false));
        });
    }

    private void requestLeave() {
        EmployeeRow e = staff.getSelectionModel().getSelectedItem();
        if (e == null) {
            Ui.info("Select an employee first");
            return;
        }
        ComboBox<String> type = new ComboBox<>(FXCollections.observableArrayList("ANNUAL", "SICK", "CASUAL", "UNPAID"));
        type.setValue("CASUAL");
        javafx.scene.control.DatePicker from = new javafx.scene.control.DatePicker(LocalDate.now().plusDays(1));
        javafx.scene.control.DatePicker to = new javafx.scene.control.DatePicker(LocalDate.now().plusDays(1));
        TextField reason = new TextField();
        GridPane g = Ui.form();
        g.addRow(0, new Label("Type"), type);
        g.addRow(1, new Label("From"), from);
        g.addRow(2, new Label("To"), to);
        g.addRow(3, new Label("Reason"), reason);
        Ui.dialog("Leave request for " + e.name(), g).showAndWait().filter(ok -> ok).ifPresent(ok -> {
            if (from.getValue() == null || to.getValue() == null) {
                Ui.error("Choose both dates");
                return;
            }
            Ui.async(() -> AppServices.get().staff.requestLeave(e.id(), type.getValue(), from.getValue(),
                    to.getValue(), reason.getText()), id -> {
                shell.toast("Leave requested", false);
                refresh();
            });
        });
    }

    private void performance() {
        EmployeeRow e = staff.getSelectionModel().getSelectedItem();
        if (e == null) {
            Ui.info("Select an employee first");
            return;
        }
        TextField score = new TextField("80");
        TextField comment = new TextField();
        GridPane g = Ui.form();
        g.addRow(0, new Label("Score (0 to 100)"), score);
        g.addRow(1, new Label("Comment"), comment);
        Ui.dialog("Performance: " + e.name(), g).showAndWait().filter(ok -> ok).ifPresent(ok -> {
            double value;
            try {
                value = Double.parseDouble(score.getText().trim());
            } catch (NumberFormatException ex) {
                Ui.error("Score must be a number");
                return;
            }
            LocalDate end = LocalDate.now();
            Ui.async(() -> {
                AppServices.get().staff.recordPerformance(e.id(), end.minusMonths(3), end, value, comment.getText());
                return null;
            }, x -> shell.toast("Performance recorded for the last three months", false));
        });
    }

    private void decide(boolean approve) {
        LeaveRow row = leaves.getSelectionModel().getSelectedItem();
        if (row == null) {
            Ui.info("Select a leave request first");
            return;
        }
        Ui.async(() -> {
            AppServices.get().staff.decideLeave(row.id(), approve);
            return row.id();
        }, x -> {
            shell.toast("Leave " + (approve ? "approved" : "rejected"), false);
            refresh();
        });
    }
}
```

## src/main/java/com/hotelmanagement/ui/Ui.java

```java
package com.hotelmanagement.ui;

import com.hotelmanagement.exception.HotelException;
import com.hotelmanagement.thread.TaskRunner;
import javafx.beans.property.SimpleStringProperty;
import javafx.geometry.Insets;
import javafx.scene.control.Alert;
import javafx.scene.control.Button;
import javafx.scene.control.ButtonType;
import javafx.scene.control.Dialog;
import javafx.scene.control.Label;
import javafx.scene.control.TableColumn;
import javafx.scene.control.TableView;
import javafx.scene.control.TextField;
import javafx.scene.layout.GridPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Priority;
import javafx.scene.layout.Region;
import javafx.scene.layout.VBox;

import java.util.Optional;
import java.util.concurrent.Callable;
import java.util.function.Consumer;
import java.util.function.Function;

/** Small helpers shared by every screen: alerts, buttons, tables, dialogs and background calls. */
public final class Ui {

    private Ui() {
    }

    public static void error(String message) {
        Alert alert = new Alert(Alert.AlertType.ERROR, message, ButtonType.OK);
        alert.setHeaderText("Something needs your attention");
        alert.showAndWait();
    }

    public static void info(String message) {
        Alert alert = new Alert(Alert.AlertType.INFORMATION, message, ButtonType.OK);
        alert.setHeaderText(null);
        alert.showAndWait();
    }

    /** Confirmation dialog for destructive or financial actions (UI requirement: confirmation dialogs). */
    public static boolean confirm(String message) {
        Alert alert = new Alert(Alert.AlertType.CONFIRMATION, message, ButtonType.YES, ButtonType.NO);
        alert.setHeaderText("Please confirm");
        Optional<ButtonType> answer = alert.showAndWait();
        return answer.isPresent() && answer.get() == ButtonType.YES;
    }

    public static Button button(String text, Runnable action, String... styles) {
        Button b = new Button(text);
        b.setOnAction(e -> action.run());
        b.getStyleClass().add("btn");
        for (String s : styles) {
            b.getStyleClass().add(s);
        }
        return b;
    }

    public static Label heading(String text) {
        Label l = new Label(text);
        l.getStyleClass().add("page-title");
        return l;
    }

    public static Label muted(String text) {
        Label l = new Label(text);
        l.getStyleClass().add("muted");
        l.setWrapText(true);
        return l;
    }

    public static TextField search(String prompt) {
        TextField f = new TextField();
        f.setPromptText(prompt);
        f.setPrefWidth(260);
        return f;
    }

    public static HBox toolbar(javafx.scene.Node... nodes) {
        HBox box = new HBox(10, nodes);
        box.setPadding(new Insets(0, 0, 12, 0));
        box.getStyleClass().add("toolbar");
        return box;
    }

    public static Region spacer() {
        Region r = new Region();
        HBox.setHgrow(r, Priority.ALWAYS);
        return r;
    }

    public static <T> TableView<T> table() {
        TableView<T> t = new TableView<>();
        t.setColumnResizePolicy(TableView.CONSTRAINED_RESIZE_POLICY_FLEX_LAST_COLUMN);
        t.setPlaceholder(new Label("No records to show"));
        VBox.setVgrow(t, Priority.ALWAYS);
        return t;
    }

    /** A text column. The function returns any value; null shows as an empty cell. */
    public static <T> TableColumn<T, String> col(String title, Function<T, ?> value, double width) {
        TableColumn<T, String> c = new TableColumn<>(title);
        c.setCellValueFactory(cell -> new SimpleStringProperty(text(value.apply(cell.getValue()))));
        c.setPrefWidth(width);
        return c;
    }

    /** A dialog with OK and Cancel. The content grid is filled by the caller. */
    public static Dialog<Boolean> dialog(String title, GridPane content) {
        Dialog<Boolean> d = new Dialog<>();
        d.setTitle(title);
        d.setHeaderText(null);
        d.getDialogPane().setContent(content);
        d.getDialogPane().getButtonTypes().addAll(ButtonType.OK, ButtonType.CANCEL);
        d.setResultConverter(bt -> bt == ButtonType.OK);
        d.getDialogPane().getStylesheets().add(Ui.class.getResource("/css/app.css").toExternalForm());
        return d;
    }

    public static GridPane form() {
        GridPane g = new GridPane();
        g.setHgap(12);
        g.setVgap(10);
        g.setPadding(new Insets(16));
        return g;
    }

    /**
     * Runs slow work off the FX thread. Success and failure are both delivered on the FX thread.
     * Domain errors show their message; anything else shows a generic message and is logged.
     */
    public static <T> void async(Callable<T> work, Consumer<T> onSuccess) {
        TaskRunner.run(work, onSuccess, Ui::showFailure);
    }

    public static void showFailure(Throwable t) {
        if (t instanceof HotelException h) {
            error(h.userMessage());
        } else {
            java.util.logging.Logger.getLogger("hms").log(java.util.logging.Level.SEVERE, "Unexpected failure", t);
            error("Something went wrong. The details were written to the log.");
        }
    }

    public static String money(com.hotelmanagement.model.value.Money m) {
        return m == null ? "" : m.format();
    }

    public static String text(Object o) {
        return o == null ? "" : o.toString();
    }
}
```

## src/main/resources/css/app.css

```css
/* Hotel Management System - light theme. Colours are named lookups so a dark theme can override them. */

.root {
    -fx-font-family: "Segoe UI", "Helvetica Neue", Arial, sans-serif;
    -fx-font-size: 13px;
    -fx-background-color: #F4F6F9;
    -hms-primary: #1F4E79;
    -hms-primary-hover: #183D5F;
    -hms-accent: #2E86AB;
    -hms-success: #2E7D32;
    -hms-danger: #C62828;
    -hms-warning: #B26A00;
    -hms-text: #1C2733;
    -hms-muted: #5B6B7A;
    -hms-card: #FFFFFF;
    -hms-border: #D9DEE5;
    -hms-sidebar: #13283D;
}

/* ---- Shell ----------------------------------------------------------- */

.top-bar {
    -fx-background-color: -hms-card;
    -fx-border-color: transparent transparent -hms-border transparent;
    -fx-border-width: 0 0 1 0;
}

.brand {
    -fx-font-size: 17px;
    -fx-font-weight: bold;
    -fx-text-fill: -hms-primary;
}

.user-label {
    -fx-text-fill: -hms-muted;
}

.sidebar {
    -fx-background-color: -hms-sidebar;
    -fx-min-width: 200px;
    -fx-pref-width: 200px;
}

.nav-button {
    -fx-background-color: transparent;
    -fx-text-fill: #D7E3EE;
    -fx-alignment: CENTER-LEFT;
    -fx-padding: 10 14 10 14;
    -fx-background-radius: 6;
}

.nav-button:hover {
    -fx-background-color: rgba(255, 255, 255, 0.08);
}

.nav-button.nav-active {
    -fx-background-color: -hms-accent;
    -fx-text-fill: white;
    -fx-font-weight: bold;
}

.status-bar {
    -fx-background-color: -hms-card;
    -fx-border-color: -hms-border transparent transparent transparent;
}

.toast {
    -fx-font-size: 13px;
}

.toast-ok {
    -fx-text-fill: -hms-success;
}

.toast-error {
    -fx-text-fill: -hms-danger;
    -fx-font-weight: bold;
}

/* ---- Typography ------------------------------------------------------ */

.page-title {
    -fx-font-size: 22px;
    -fx-font-weight: bold;
    -fx-text-fill: -hms-text;
    -fx-padding: 0 0 6 0;
}

.section-title {
    -fx-font-size: 14px;
    -fx-font-weight: bold;
    -fx-text-fill: -hms-text;
}

.muted {
    -fx-text-fill: -hms-muted;
}

.title-label {
    -fx-font-size: 28px;
    -fx-font-weight: bold;
    -fx-text-fill: -hms-primary;
}

.status-label {
    -fx-font-size: 14px;
    -fx-text-fill: -hms-muted;
}

.status-ok {
    -fx-text-fill: -hms-success;
    -fx-font-weight: bold;
}

.status-error {
    -fx-text-fill: -hms-danger;
    -fx-font-weight: bold;
}

/* ---- Buttons --------------------------------------------------------- */

.btn {
    -fx-background-color: #E9EEF4;
    -fx-text-fill: -hms-text;
    -fx-background-radius: 6;
    -fx-padding: 7 14 7 14;
    -fx-cursor: hand;
}

.btn:hover {
    -fx-background-color: #DCE4ED;
}

.btn-primary {
    -fx-background-color: -hms-primary;
    -fx-text-fill: white;
    -fx-font-weight: bold;
}

.btn-primary:hover {
    -fx-background-color: -hms-primary-hover;
}

.btn-danger {
    -fx-background-color: -hms-danger;
    -fx-text-fill: white;
}

.btn-ghost {
    -fx-background-color: transparent;
    -fx-text-fill: -hms-primary;
    -fx-border-color: -hms-border;
    -fx-border-radius: 6;
    -fx-background-radius: 6;
}

.nav-button.btn {
    -fx-background-radius: 6;
}

/* ---- Cards ----------------------------------------------------------- */

.stat-card {
    -fx-background-color: -hms-card;
    -fx-background-radius: 10;
    -fx-border-color: -hms-border;
    -fx-border-radius: 10;
    -fx-padding: 16;
    -fx-effect: dropshadow(gaussian, rgba(19, 40, 61, 0.06), 8, 0, 0, 2);
}

.card-title {
    -fx-text-fill: -hms-muted;
    -fx-font-size: 12px;
}

.card-value {
    -fx-font-size: 22px;
    -fx-font-weight: bold;
    -fx-text-fill: -hms-text;
}

.detail-text {
    -fx-font-family: "Consolas", "Courier New", monospace;
    -fx-font-size: 12px;
}

/* ---- Login ----------------------------------------------------------- */

.login-root {
    -fx-background-color: linear-gradient(to bottom right, #13283D, #2E86AB);
}

.login-card {
    -fx-background-color: -hms-card;
    -fx-background-radius: 14;
    -fx-effect: dropshadow(gaussian, rgba(0, 0, 0, 0.25), 24, 0, 0, 6);
}

.login-title {
    -fx-font-size: 22px;
    -fx-font-weight: bold;
    -fx-text-fill: -hms-primary;
}

/* ---- Show/hide password ---------------------------------------------- */

.reveal-button {
    -fx-background-color: transparent;
    -fx-padding: 4 8 4 8;
    -fx-cursor: hand;
}

.reveal-button:hover {
    -fx-background-color: rgba(31, 78, 121, 0.10);
}

.eye-icon {
    -fx-fill: -hms-muted;
    -fx-scale-x: 0.9;
    -fx-scale-y: 0.9;
}

.reveal-button:selected .eye-icon {
    -fx-fill: -hms-primary;
}

/* ---- Tables ---------------------------------------------------------- */

.table-view {
    -fx-background-color: -hms-card;
    -fx-border-color: -hms-border;
    -fx-border-radius: 6;
}
```

## src/main/resources/css/dark.css

```css
/* Dark theme. Loaded after app.css and removed to return to light. Overrides the named colour tokens. */

.root {
    -fx-background-color: #0F1B27;
    -hms-card: #172636;
    -hms-text: #E7EEF5;
    -hms-muted: #9AB0C4;
    -hms-border: #2A3E52;
    -hms-primary: #7FB6E0;
    -hms-primary-hover: #9CC8EA;
    -hms-sidebar: #0A1620;
    -hms-success: #7BD389;
    -hms-danger: #FF8A80;
}

.label {
    -fx-text-fill: -hms-text;
}

.btn {
    -fx-background-color: #22384E;
    -fx-text-fill: -hms-text;
}

.btn:hover {
    -fx-background-color: #2C4A66;
}

.btn-primary {
    -fx-background-color: #2E86AB;
    -fx-text-fill: white;
}

.btn-ghost {
    -fx-background-color: transparent;
    -fx-text-fill: -hms-primary;
}

.table-view .column-header, .table-view .column-header-background {
    -fx-background-color: #1F3347;
}

.table-row-cell {
    -fx-background-color: #172636;
}

.table-cell {
    -fx-text-fill: -hms-text;
}

.text-field, .combo-box-base, .text-area, .spinner, .date-picker .text-field {
    -fx-background-color: #22384E;
    -fx-text-fill: -hms-text;
    -fx-prompt-text-fill: -hms-muted;
}

.tab-pane > .tab-header-area > .tab-header-background {
    -fx-background-color: #172636;
}

.tab-label {
    -fx-text-fill: -hms-text;
}

.login-card {
    -fx-background-color: #172636;
}

.login-root {
    -fx-background-color: linear-gradient(to bottom right, #0A1620, #1E5A78);
}

.top-bar, .status-bar {
    -fx-background-color: #172636;
}

.stat-card {
    -fx-background-color: #172636;
    -fx-border-color: #2A3E52;
}

.detail-text {
    -fx-control-inner-background: #172636;
    -fx-text-fill: -hms-text;
}

.table-view {
    -fx-background-color: #172636;
    -fx-border-color: #2A3E52;
}
```

## src/test/java/com/hotelmanagement/config/DatabaseConfigTest.java

```java
package com.hotelmanagement.config;

import com.hotelmanagement.exception.DatabaseOperationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class DatabaseConfigTest {

    @Test
    void constructorAcceptsValidMySqlSettings() {
        DatabaseConfig config = new DatabaseConfig("jdbc:mysql://localhost:3306/hotel_management", "hms_app", "secret");
        assertEquals("hms_app", config.getUser());
        assertEquals("secret", config.getPassword());
    }

    @Test
    void constructorRejectsNonMySqlUrl() {
        assertThrows(IllegalArgumentException.class,
                () -> new DatabaseConfig("jdbc:postgresql://localhost/db", "u", "p"));
    }

    @Test
    void constructorRejectsBlankUser() {
        assertThrows(IllegalArgumentException.class,
                () -> new DatabaseConfig("jdbc:mysql://localhost/db", "  ", "p"));
    }

    @Test
    void toStringNeverShowsPassword() {
        DatabaseConfig config = new DatabaseConfig("jdbc:mysql://localhost/db", "u", "very-secret");
        assertFalse(config.toString().contains("very-secret"));
    }

    @Test
    void loadsFromPropertiesFile(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("db.properties");
        Files.writeString(file, """
                db.url=jdbc:mysql://localhost:3306/hotel_management
                db.user=hms_app
                db.password=pw123
                """);
        DatabaseConfig config = DatabaseConfig.fromFile(file);
        assertEquals("hms_app", config.getUser());
        assertEquals("pw123", config.getPassword());
    }

    @Test
    void missingKeyInFileIsReportedAsDatabaseOperationException(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("db.properties");
        Files.writeString(file, "db.url=jdbc:mysql://localhost/db\n");
        assertThrows(DatabaseOperationException.class, () -> DatabaseConfig.fromFile(file));
    }

    @Test
    void missingFileIsReportedAsDatabaseOperationException(@TempDir Path dir) {
        assertThrows(DatabaseOperationException.class, () -> DatabaseConfig.fromFile(dir.resolve("none.properties")));
    }
}
```

## src/test/java/com/hotelmanagement/model/ModelRulesTest.java

```java
package com.hotelmanagement.model;

import com.hotelmanagement.exception.InsufficientStockException;
import com.hotelmanagement.exception.InvalidReservationException;
import com.hotelmanagement.exception.InvalidRoomStatusTransitionException;
import com.hotelmanagement.exception.PaymentFailedException;
import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.billing.BankTransferPayment;
import com.hotelmanagement.model.billing.CardPayment;
import com.hotelmanagement.model.billing.CashPayment;
import com.hotelmanagement.model.billing.Invoice;
import com.hotelmanagement.model.billing.InvoiceItem;
import com.hotelmanagement.model.billing.InvoiceStatus;
import com.hotelmanagement.model.billing.MobilePayment;
import com.hotelmanagement.model.billing.Payment;
import com.hotelmanagement.model.billing.PaymentFactory;
import com.hotelmanagement.model.billing.PaymentMethod;
import com.hotelmanagement.model.operations.InventoryItem;
import com.hotelmanagement.model.operations.Reservation;
import com.hotelmanagement.model.operations.ReservationStatus;
import com.hotelmanagement.model.room.Room;
import com.hotelmanagement.model.room.RoomCategory;
import com.hotelmanagement.model.room.RoomFactory;
import com.hotelmanagement.model.room.RoomStatus;
import com.hotelmanagement.model.user.Accountant;
import com.hotelmanagement.model.user.Administrator;
import com.hotelmanagement.model.user.HousekeepingStaff;
import com.hotelmanagement.model.user.Receptionist;
import com.hotelmanagement.model.user.User;
import com.hotelmanagement.model.user.UserFactory;
import com.hotelmanagement.model.value.DateRange;
import com.hotelmanagement.model.value.Money;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;

/** Unit tests for the domain rules. No database is needed. */
class ModelRulesTest {

    // ---- Money and dates -------------------------------------------------

    @Test
    void moneyRoundsToTwoDecimalsHalfUp() {
        assertEquals("10.01", Money.of("10.005").toString());
        assertEquals("1,234.50", Money.of("1234.5").format());
    }

    @Test
    void moneyPercentIsExact() {
        assertEquals(Money.of("1040.00"), Money.of("10400").percent(BigDecimal.valueOf(10)));
    }

    @Test
    void dateRangeRejectsEndBeforeStart() {
        assertThrows(ValidationException.class,
                () -> new DateRange(LocalDate.of(2031, 3, 10), LocalDate.of(2031, 3, 10)));
    }

    @Test
    void dateRangeHalfOpenOverlapAllowsSameDayTurnover() throws Exception {
        DateRange first = new DateRange(LocalDate.of(2031, 3, 10), LocalDate.of(2031, 3, 12));
        DateRange turnover = new DateRange(LocalDate.of(2031, 3, 12), LocalDate.of(2031, 3, 14));
        DateRange clash = new DateRange(LocalDate.of(2031, 3, 11), LocalDate.of(2031, 3, 13));
        assertFalse(first.overlaps(turnover));
        assertTrue(first.overlaps(clash));
        assertEquals(2, first.nights());
    }

    // ---- Room lifecycle ---------------------------------------------------

    @Test
    void roomStatusFollowsAllowedTransitions() throws Exception {
        Room room = RoomFactory.create(RoomCategory.DELUXE, "201", 2, Money.of(5500));
        room.changeStatus(RoomStatus.RESERVED);
        room.changeStatus(RoomStatus.OCCUPIED);
        room.changeStatus(RoomStatus.CLEANING);
        room.changeStatus(RoomStatus.AVAILABLE);
        assertEquals(RoomStatus.AVAILABLE, room.getStatus());
    }

    @Test
    void invalidRoomTransitionIsRejected() throws Exception {
        Room room = RoomFactory.create(RoomCategory.STANDARD, "101", 1, Money.of(3500));
        // AVAILABLE -> CLEANING is not in the transition table
        assertThrows(InvalidRoomStatusTransitionException.class, () -> room.changeStatus(RoomStatus.CLEANING));
        assertEquals(RoomStatus.AVAILABLE, room.getStatus());
    }

    @Test
    void occupiedRoomCannotBecomeAvailableDirectly() {
        assertFalse(RoomStatus.OCCUPIED.canTransitionTo(RoomStatus.AVAILABLE));
        assertTrue(RoomStatus.OCCUPIED.canTransitionTo(RoomStatus.CLEANING));
    }

    @Test
    void transitionExceptionNamesTheRoom() throws Exception {
        Room room = RoomFactory.create(RoomCategory.STANDARD, "102", 1, Money.of(3500));
        room.restoreStatus(RoomStatus.OCCUPIED);
        InvalidRoomStatusTransitionException e = assertThrows(InvalidRoomStatusTransitionException.class,
                () -> room.changeStatus(RoomStatus.AVAILABLE));
        assertTrue(e.getMessage().contains("102"));
    }

    @Test
    void roomNumberMustBeDigits() {
        assertThrows(ValidationException.class,
                () -> RoomFactory.create(RoomCategory.STANDARD, "A1", 1, Money.of(3500)));
    }

    @Test
    void eachCategoryBuildsItsOwnSubclass() throws Exception {
        for (RoomCategory c : RoomCategory.values()) {
            Room room = RoomFactory.create(c, "301", 3, Money.of(1000));
            assertEquals(c, room.getCategory(), "subclass must report its own category");
        }
    }

    // ---- Payments (inheritance and polymorphism) -------------------------

    @Test
    void cashPaymentNeedsNoReference() throws Exception {
        Payment p = new CashPayment(1, Money.of(100), null, null);
        assertEquals(PaymentMethod.CASH, p.getMethod());
        p.process();
    }

    @Test
    void cardPaymentRejectsFullCardNumber() {
        PaymentFailedException e = assertThrows(PaymentFailedException.class,
                () -> new CardPayment(1, Money.of(100), "4111111111111111", null));
        assertTrue(e.getMessage().contains("Full card numbers"));
    }

    @Test
    void cardPaymentAcceptsLastFourDigits() throws Exception {
        assertEquals("1111", new CardPayment(1, Money.of(100), "1111", null).getReference());
    }

    @Test
    void bankTransferNeedsBankReference() {
        assertThrows(PaymentFailedException.class, () -> new BankTransferPayment(1, Money.of(50), "AB", null));
    }

    @Test
    void mobilePaymentNeedsProviderTransactionId() {
        assertThrows(PaymentFailedException.class, () -> new MobilePayment(1, Money.of(50), "bad id!", null));
    }

    @Test
    void paymentAmountMustBePositive() {
        assertThrows(PaymentFailedException.class, () -> new CashPayment(1, Money.ZERO, null, null));
    }

    @Test
    void factoryReturnsTheMatchingSubclass() throws Exception {
        Payment p = PaymentFactory.create(PaymentMethod.MOBILE_FINANCIAL, 7, Money.of(900), "MFS-778899");
        assertTrue(p instanceof MobilePayment);
        assertEquals(7, p.getInvoiceId());
    }

    // ---- Invoice arithmetic ----------------------------------------------

    @Test
    void invoiceTotalsIncludeDiscountBeforeTax() throws Exception {
        Invoice inv = new Invoice("INV-T1", null, null, BigDecimal.valueOf(10));
        inv.addItem(new InvoiceItem(InvoiceItem.Type.ROOM, "Suite, 2 nights", 2, Money.of(14000), null, null));
        inv.setDiscount(Money.of(2800));
        assertEquals(Money.of(28000), inv.subtotal());
        assertEquals(Money.of(2520), inv.taxAmount());          // 10% of (28000 - 2800)
        assertEquals(Money.of(27720), inv.total());
        assertEquals(InvoiceStatus.OPEN, inv.getStatus());
    }

    @Test
    void paymentCannotExceedBalance() throws Exception {
        Invoice inv = new Invoice("INV-T2", null, null, BigDecimal.ZERO);
        inv.addItem(new InvoiceItem(InvoiceItem.Type.SERVICE, "Laundry", 1, Money.of(500), null, null));
        assertThrows(PaymentFailedException.class, () -> inv.applyPayment(Money.of(501)));
        inv.applyPayment(Money.of(200));
        assertEquals(InvoiceStatus.PARTIALLY_PAID, inv.getStatus());
        assertEquals(Money.of(300), inv.balanceDue());
        inv.applyPayment(Money.of(300));
        assertEquals(InvoiceStatus.PAID, inv.getStatus());
        assertTrue(inv.balanceDue().isZero());
    }

    @Test
    void refundCannotExceedPaidAmount() throws Exception {
        Invoice inv = new Invoice("INV-T3", null, null, BigDecimal.ZERO);
        inv.addItem(new InvoiceItem(InvoiceItem.Type.SERVICE, "Minibar", 1, Money.of(100), null, null));
        inv.applyPayment(Money.of(100));
        assertThrows(PaymentFailedException.class, () -> inv.applyRefund(Money.of(101)));
        inv.applyRefund(Money.of(40));
        assertEquals(InvoiceStatus.PARTIALLY_PAID, inv.getStatus());
        assertEquals(Money.of(40), inv.balanceDue());
    }

    @Test
    void invoiceItemQuantityMustBeAtLeastOne() {
        assertThrows(ValidationException.class,
                () -> new InvoiceItem(InvoiceItem.Type.SERVICE, "x", 0, Money.of(1), null, null));
    }

    // ---- Reservations -----------------------------------------------------

    @Test
    void percentDiscountIsCappedAtRoomCharge() throws Exception {
        Reservation r = new Reservation("HMS-TEST", 1, new DateRange(LocalDate.of(2031, 1, 1), LocalDate.of(2031, 1, 3)));
        r.addRoom(new Reservation.RoomLine(1, "101", Money.of(3500)));
        r.setDiscount(Reservation.DiscountType.PERCENT, BigDecimal.valueOf(10));
        assertEquals(Money.of(7000), r.roomCharge());
        assertEquals(Money.of(700), r.discountFor(r.roomCharge()));
        assertEquals(Money.of(6300), r.estimateBeforeTax());
    }

    @Test
    void fixedDiscountNeverExceedsCharge() throws Exception {
        Reservation r = new Reservation("HMS-TEST", 1, new DateRange(LocalDate.of(2031, 1, 1), LocalDate.of(2031, 1, 2)));
        r.addRoom(new Reservation.RoomLine(1, "101", Money.of(3500)));
        r.setDiscount(Reservation.DiscountType.FIXED, BigDecimal.valueOf(9000));
        assertEquals(Money.of(3500), r.discountFor(r.roomCharge()));
    }

    @Test
    void reservationStatusMovesFollowTheRules() {
        assertTrue(ReservationStatus.CONFIRMED.canMoveTo(ReservationStatus.CHECKED_IN));
        assertFalse(ReservationStatus.CHECKED_IN.canMoveTo(ReservationStatus.CANCELLED));
        assertFalse(ReservationStatus.CANCELLED.canMoveTo(ReservationStatus.CONFIRMED));
    }

    @Test
    void cancelledReservationCannotBeCheckedIn() throws Exception {
        Reservation r = new Reservation("HMS-TEST", 1, new DateRange(LocalDate.of(2031, 1, 1), LocalDate.of(2031, 1, 3)));
        r.cancel("Plans changed");
        assertThrows(InvalidReservationException.class, () -> r.moveTo(ReservationStatus.CHECKED_IN));
    }

    @Test
    void cancellationNeedsAReason() throws Exception {
        Reservation r = new Reservation("HMS-TEST", 1, new DateRange(LocalDate.of(2031, 1, 1), LocalDate.of(2031, 1, 3)));
        assertThrows(ValidationException.class, () -> r.cancel("  "));
    }

    @Test
    void datesCannotChangeAfterCheckIn() throws Exception {
        Reservation r = new Reservation("HMS-TEST", 1, new DateRange(LocalDate.of(2031, 1, 1), LocalDate.of(2031, 1, 3)));
        r.restoreStatus(ReservationStatus.CHECKED_IN);
        assertThrows(InvalidReservationException.class,
                () -> r.changeStay(new DateRange(LocalDate.of(2031, 1, 2), LocalDate.of(2031, 1, 4))));
    }

    // ---- Inventory ---------------------------------------------------------

    @Test
    void stockCannotGoNegative() throws Exception {
        InventoryItem item = new InventoryItem("LIN-TOW-001", "Bath towel", "piece", 5, 10, Money.of(350));
        assertTrue(item.isLowStock());
        assertThrows(InsufficientStockException.class, () -> item.stockOut(6));
        item.stockOut(5);
        assertEquals(0, item.getQuantityOnHand());
    }

    // ---- Users (inheritance, lockout) -------------------------------------

    @Test
    void roleSubclassesOverrideDashboardTitle() throws Exception {
        User admin = new Administrator("admin", "Admin");
        User housekeeping = new HousekeepingStaff("hkeeper", "Kamal");
        assertNotEquals(admin.dashboardTitle(), housekeeping.dashboardTitle());
        assertEquals(Role.HOUSEKEEPING, housekeeping.getRole());
    }

    @Test
    void factoryBuildsCorrectSubclass() throws Exception {
        User u = UserFactory.create(Role.ACCOUNTANT, "acc", "Sadia");
        assertTrue(u instanceof Accountant);
    }

    @Test
    void accountLocksAfterFailedAttempts() throws Exception {
        User u = new Receptionist("reception", "Rahim");
        LocalDateTime now = LocalDateTime.of(2031, 1, 1, 9, 0);
        for (int i = 0; i < 5; i++) {
            u.recordFailedAttempt(5, 15, now);
        }
        assertTrue(u.isLocked(now.plusMinutes(10)));
        assertFalse(u.isLocked(now.plusMinutes(16)));
    }

    @Test
    void successfulLoginClearsLock() throws Exception {
        User u = new Receptionist("reception", "Rahim");
        LocalDateTime now = LocalDateTime.of(2031, 1, 1, 9, 0);
        u.recordFailedAttempt(1, 15, now);
        assertTrue(u.isLocked(now));
        u.recordSuccessfulLogin(now);
        assertFalse(u.isLocked(now));
        assertEquals(0, u.getFailedAttempts());
    }

    @Test
    void passwordMustBeStoredAsBCryptHash() throws Exception {
        User u = new Receptionist("reception", "Rahim");
        assertThrows(IllegalArgumentException.class, () -> u.setPasswordHash("plain-text"));
        u.setPasswordHash("$2a$12$abcdefghijklmnopqrstuuabcdefghijklmnopqrstuvwxyz0123");
    }

    @Test
    void usernameRejectsSpaces() {
        assertThrows(ValidationException.class, () -> new Receptionist("bad name", "Rahim"));
    }
}
```

## src/test/java/com/hotelmanagement/repository/ConnectionManagerDbTest.java

```java
package com.hotelmanagement.repository;

import com.hotelmanagement.config.DatabaseConfig;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Database test against the real MySQL schema. It is skipped automatically when
 * the credentials file is missing, so the build still passes on a machine
 * without MySQL.
 */
class ConnectionManagerDbTest {

    private static ConnectionManager manager;

    @BeforeAll
    static void setUp() throws Exception {
        Path settings = Path.of(System.getProperty("user.home"), ".hotel-management", "db.properties");
        Assumptions.assumeTrue(Files.exists(settings), "No db.properties found; skipping database test");
        manager = ConnectionManager.initialise(DatabaseConfig.load());
    }

    @AfterAll
    static void tearDown() {
        ConnectionManager.shutdown();
    }

    @Test
    void poolConnectsToHotelDatabase() throws Exception {
        assertTrue(manager.isHealthy());
        try (Connection c = manager.getConnection();
             Statement s = c.createStatement();
             ResultSet rs = s.executeQuery("SELECT DATABASE()")) {
            assertTrue(rs.next());
            assertEquals("hotel_management", rs.getString(1));
        }
    }

    @Test
    void sampleDataIsPresent() throws Exception {
        try (Connection c = manager.getConnection();
             Statement s = c.createStatement();
             ResultSet rs = s.executeQuery("SELECT COUNT(*) FROM rooms")) {
            assertTrue(rs.next());
            assertEquals(32, rs.getInt(1), "Sample data loads 32 rooms (database/03_sample_data.sql)");
        }
    }
}
```

## src/test/java/com/hotelmanagement/repository/DatabaseOperationTest.java

```java
package com.hotelmanagement.repository;

import com.hotelmanagement.exception.DatabaseOperationException;
import com.hotelmanagement.support.TestDb;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.*;

/** Database error handling: SQL errors become readable messages and the transaction is rolled back. */
class DatabaseOperationTest {

    @Test
    void duplicateKeyMapsToPlainMessage() {
        assertTrue(Database.friendly(new SQLException("Duplicate entry", "23000", 1062)).contains("already exists"));
    }

    @Test
    void missingLinkMapsToPlainMessage() {
        assertTrue(Database.friendly(new SQLException("fk", "23000", 1452)).contains("linked record"));
    }

    @Test
    void unknownErrorDoesNotLeakSqlText() {
        String message = Database.friendly(new SQLException("SELECT secret FROM users", "42000", 9999));
        assertFalse(message.contains("secret"));
    }

    @BeforeAll
    static void setUp() throws Exception {
        Assumptions.assumeTrue(TestDb.available(), "No database credentials; skipping");
        TestDb.init();
    }

    @Test
    void failedTransactionIsRolledBackAndReportedClearly() throws Exception {
        int before = countRoles();
        DatabaseOperationException e = assertThrows(DatabaseOperationException.class, () ->
                Database.transact(c -> {
                    try (PreparedStatement ps = c.prepareStatement(
                            "INSERT INTO roles (code, name) VALUES ('TEST_ROLE_ROLLBACK', 'temp')")) {
                        ps.executeUpdate();
                    }
                    try (PreparedStatement ps = c.prepareStatement(
                            "INSERT INTO roles (code, name) VALUES ('ADMIN', 'duplicate')")) {
                        ps.executeUpdate();
                    }
                    return null;
                }));
        assertTrue(e.userMessage().contains("already exists"), e.userMessage());
        assertEquals(before, countRoles(), "the first insert must be rolled back");
    }

    private static int countRoles() throws Exception {
        return Database.read(c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT COUNT(*) FROM roles");
                 ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        });
    }
}
```

## src/test/java/com/hotelmanagement/security/PasswordHasherTest.java

```java
package com.hotelmanagement.security;

import com.hotelmanagement.exception.ValidationException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PasswordHasherTest {

    private final PasswordHasher hasher = new PasswordHasher();

    @Test
    void hashIsBCryptAndNeverEqualsPlainText() throws Exception {
        String hash = hasher.hash("Reception@123");
        assertTrue(hash.startsWith("$2"));
        assertNotEquals("Reception@123", hash);
    }

    @Test
    void correctPasswordMatchesAndWrongOneDoesNot() throws Exception {
        String hash = hasher.hash("Reception@123");
        assertTrue(hasher.matches("Reception@123", hash));
        assertFalse(hasher.matches("reception@123", hash));
    }

    @Test
    void samepasswordGetsDifferentSalts() throws Exception {
        assertNotEquals(hasher.hash("Manager@123"), hasher.hash("Manager@123"));
    }

    @Test
    void policyRejectsShortAndLetterOnlyPasswords() {
        assertThrows(ValidationException.class, () -> PasswordPolicy.check("abc1"));
        assertThrows(ValidationException.class, () -> PasswordPolicy.check("onlyletters"));
        assertThrows(ValidationException.class, () -> PasswordPolicy.check("12345678"));
    }

    @Test
    void placeholderHashNeverMatches() {
        assertFalse(hasher.matches("anything", "NEEDS_HASH"));
    }
}
```

## src/test/java/com/hotelmanagement/service/AuthServiceDbTest.java

```java
package com.hotelmanagement.service;

import com.hotelmanagement.exception.AuthenticationException;
import com.hotelmanagement.exception.AuthorizationException;
import com.hotelmanagement.model.Role;
import com.hotelmanagement.security.SessionContext;
import com.hotelmanagement.support.TestDb;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;

import static org.junit.jupiter.api.Assertions.*;

/** Sign-in, lockout, and role-based access against the real database (FR-01, NFR-06, NFR-07). */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class AuthServiceDbTest {

    @BeforeAll
    static void setUp() throws Exception {
        Assumptions.assumeTrue(TestDb.available(), "No database credentials; skipping");
        TestDb.init();
    }

    @AfterAll
    static void tearDown() throws Exception {
        if (TestDb.available()) {
            TestDb.signIn("admin", "Admin@123");
            try {
                TestDb.cleanup();
            } finally {
                TestDb.signOut();
            }
        }
    }

    @Test
    @Order(1)
    void demoReceptionistSignsInWithCorrectPassword() throws Exception {
        var session = AppServices.get().authService.login("reception", "Reception@123");
        assertEquals(Role.RECEPTIONIST, session.getUser().getRole());
        assertTrue(session.getUser().hasPermission(com.hotelmanagement.model.Permission.RESERVATION_MANAGE));
        assertFalse(session.getUser().hasPermission(com.hotelmanagement.model.Permission.REFUND_MANAGE),
                "Receptionists must not refund (Phase 1, section 7)");
        TestDb.signOut();
    }

    @Test
    @Order(2)
    void wrongPasswordIsRefusedWithGenericMessage() {
        AuthenticationException e = assertThrows(AuthenticationException.class,
                () -> AppServices.get().authService.login("reception", "wrong-password-1"));
        assertEquals("Invalid username or password", e.userMessage());
        assertTrue(SessionContext.current().isEmpty());
    }

    @Test
    @Order(3)
    void unknownUserGetsTheSameMessageAsWrongPassword() {
        AuthenticationException e = assertThrows(AuthenticationException.class,
                () -> AppServices.get().authService.login("nobody-here", "whatever1"));
        assertEquals("Invalid username or password", e.userMessage(),
                "Messages must not reveal whether a username exists");
    }

    @Test
    @Order(4)
    void accountLocksAfterFiveFailuresAndCorrectPasswordIsStillRefused() throws Exception {
        TestDb.signIn("admin", "Admin@123");
        boolean exists = AppServices.get().users.list().stream().anyMatch(u -> u.getUsername().equals("test_lock"));
        if (!exists) {
            AppServices.get().users.create("test_lock", "Lock Test", null, Role.RECEPTIONIST, "Locked@123");
        }
        var lockUser = AppServices.get().users.list().stream()
                .filter(u -> u.getUsername().equals("test_lock")).findFirst().orElseThrow();
        AppServices.get().users.resetPassword(lockUser, "Locked@123");
        AppServices.get().users.unlock(lockUser);
        TestDb.signOut();

        for (int i = 0; i < 5; i++) {
            assertThrows(AuthenticationException.class,
                    () -> AppServices.get().authService.login("test_lock", "wrong-password-9"));
        }
        AuthenticationException locked = assertThrows(AuthenticationException.class,
                () -> AppServices.get().authService.login("test_lock", "Locked@123"));
        assertTrue(locked.userMessage().startsWith("Account is locked"), locked.userMessage());
    }

    @Test
    @Order(5)
    void administratorCanUnlockAndUserCanSignInAgain() throws Exception {
        TestDb.signIn("admin", "Admin@123");
        var user = AppServices.get().users.list().stream()
                .filter(u -> u.getUsername().equals("test_lock")).findFirst().orElseThrow();
        AppServices.get().users.unlock(user);
        TestDb.signOut();

        var session = AppServices.get().authService.login("test_lock", "Locked@123");
        assertEquals("test_lock", session.getUser().getUsername());
        TestDb.signOut();
    }

    @Test
    @Order(6)
    void receptionistCannotOpenAdministration() throws Exception {
        TestDb.signIn("reception", "Reception@123");
        assertThrows(AuthorizationException.class, () -> AppServices.get().users.list());
        assertThrows(AuthorizationException.class, () -> AppServices.get().audit.recent(10));
        TestDb.signOut();
    }

    @Test
    @Order(7)
    void salaryIsHiddenFromManagerButVisibleToAdministrator() throws Exception {
        // Phase 1 section 7: salary is restricted. The manager manages staff but does not see pay.
        TestDb.signIn("manager", "Manager@123");
        assertTrue(AppServices.get().staff.employees().stream().allMatch(e -> e.salary() == null),
                "Manager must not see salaries");
        TestDb.signOut();

        TestDb.signIn("admin", "Admin@123");
        assertTrue(AppServices.get().staff.employees().stream().allMatch(e -> e.salary() != null),
                "Administrator sees salaries");
        TestDb.signOut();

        TestDb.signIn("housekeeping", "Housekeeping@123");
        assertThrows(AuthorizationException.class, () -> AppServices.get().staff.employees());
        TestDb.signOut();
    }

    @Test
    @Order(8)
    void sampleDataDemoPasswordsAreNoLongerPlaceholders() throws Exception {
        TestDb.signIn("accounts", "Accounts@123");
        assertEquals("accounts", SessionContext.require().getUser().getUsername());
        TestDb.signOut();
    }
}
```

## src/test/java/com/hotelmanagement/service/BookingConcurrencyDbTest.java

```java
package com.hotelmanagement.service;

import com.hotelmanagement.exception.RoomNotAvailableException;
import com.hotelmanagement.model.operations.Guest;
import com.hotelmanagement.model.room.Room;
import com.hotelmanagement.model.value.DateRange;
import com.hotelmanagement.repository.Database;
import com.hotelmanagement.service.ReservationService.BookingRequest;
import com.hotelmanagement.model.operations.Reservation;
import com.hotelmanagement.support.TestDb;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Concurrent reservation test (Phase 1, NFR-05; ADR-0002). Many threads book the same room for
 * the same nights at the same moment. Exactly one must succeed, and the database must hold one
 * stay for those nights.
 */
class BookingConcurrencyDbTest {

    private static final int THREADS = 20;
    private static final int ROUNDS = 3;

    /** Results kept for the performance report. */
    static final List<String> RESULTS = new ArrayList<>();

    private static long guestId;

    @BeforeAll
    static void setUp() throws Exception {
        Assumptions.assumeTrue(TestDb.available(), "No database credentials; skipping");
        TestDb.init();
        TestDb.signIn("reception", "Reception@123");
        guestId = AppServices.get().guests.register("TEST Concurrent Guest", "+8801700000099", null, null, null,
                Guest.IdType.NID, "TEST-CONC-" + System.nanoTime()).getId();
    }

    @AfterAll
    static void tearDown() throws Exception {
        if (TestDb.available()) {
            TestDb.signIn("admin", "Admin@123");
            try {
                TestDb.cleanup();
            } finally {
                TestDb.signOut();
            }
        }
    }

    @Test
    void exactlyOneOfManySimultaneousBookingsWins() throws Exception {
        String[] rooms = {"101", "102", "103"};
        for (int round = 0; round < ROUNDS; round++) {
            LocalDate start = LocalDate.of(2031, 3 + round, 10);
            DateRange stay = new DateRange(start, start.plusDays(2));
            long roomId = roomId(rooms[round]);

            ExecutorService pool = Executors.newFixedThreadPool(THREADS);
            CountDownLatch gate = new CountDownLatch(1);
            AtomicInteger won = new AtomicInteger();
            AtomicInteger refused = new AtomicInteger();
            AtomicInteger other = new AtomicInteger();
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < THREADS; i++) {
                futures.add(pool.submit(() -> {
                    gate.await();
                    try {
                        AppServices.get().reservations.book(new BookingRequest(guestId, stay, List.of(roomId),
                                2, 0, Reservation.DiscountType.NONE, java.math.BigDecimal.ZERO, null));
                        won.incrementAndGet();
                    } catch (RoomNotAvailableException e) {
                        refused.incrementAndGet();
                    } catch (Exception e) {
                        other.incrementAndGet();
                    }
                    return null;
                }));
            }
            long started = System.nanoTime();
            gate.countDown();
            for (Future<?> f : futures) {
                f.get(60, TimeUnit.SECONDS);
            }
            long elapsedMs = (System.nanoTime() - started) / 1_000_000;
            pool.shutdown();

            assertEquals(1, won.get(), "Round " + round + ": exactly one booking must succeed");
            assertEquals(THREADS - 1, refused.get(), "Round " + round + ": every other booking must be refused");
            assertEquals(0, other.get(), "Round " + round + ": no unexpected errors");
            assertEquals(2, heldNights(roomId, stay), "Round " + round + ": one stay of two nights in the database");

            RESULTS.add(String.format("Round %d: %d simultaneous bookings for room %s -> %d success, %d refused, %d errors, %d ms",
                    round + 1, THREADS, rooms[round], won.get(), refused.get(), other.get(), elapsedMs));
        }
    }

    @Test
    void sequentialOverlapIsRefusedButTurnoverIsAllowed() throws Exception {
        LocalDate start = LocalDate.of(2031, 9, 1);
        long roomId = roomId("201");
        AppServices.get().reservations.book(new BookingRequest(guestId, new DateRange(start, start.plusDays(3)),
                List.of(roomId), 1, 0, Reservation.DiscountType.NONE, java.math.BigDecimal.ZERO, null));

        assertThrows(RoomNotAvailableException.class, () -> AppServices.get().reservations.book(new BookingRequest(
                guestId, new DateRange(start.plusDays(2), start.plusDays(5)), List.of(roomId), 1, 0,
                Reservation.DiscountType.NONE, java.math.BigDecimal.ZERO, null)));

        AppServices.get().reservations.book(new BookingRequest(guestId, new DateRange(start.plusDays(3), start.plusDays(5)),
                List.of(roomId), 1, 0, Reservation.DiscountType.NONE, java.math.BigDecimal.ZERO, null));
        assertEquals(5, heldNights(roomId, new DateRange(start, start.plusDays(5))));
    }

    private static long roomId(String number) throws Exception {
        return AppServices.get().rooms.list(true).stream()
                .filter(r -> r.getRoomNumber().equals(number)).findFirst()
                .map(Room::getId).orElseThrow();
    }

    private static int heldNights(long roomId, DateRange range) throws Exception {
        return Database.read(c -> {
            try (var ps = c.prepareStatement("SELECT COUNT(*) FROM room_nights WHERE room_id = ? AND stay_date >= ? AND stay_date < ?")) {
                ps.setLong(1, roomId);
                ps.setDate(2, java.sql.Date.valueOf(range.getStart()));
                ps.setDate(3, java.sql.Date.valueOf(range.getEnd()));
                try (var rs = ps.executeQuery()) {
                    rs.next();
                    return rs.getInt(1);
                }
            }
        });
    }
}
```

## src/test/java/com/hotelmanagement/service/PerformanceEvaluationDbTest.java

```java
package com.hotelmanagement.service;

import com.hotelmanagement.model.billing.Invoice;
import com.hotelmanagement.model.billing.InvoiceItem;
import com.hotelmanagement.model.billing.PaymentMethod;
import com.hotelmanagement.model.operations.Guest;
import com.hotelmanagement.model.operations.Reservation;
import com.hotelmanagement.model.room.RoomCategory;
import com.hotelmanagement.model.value.DateRange;
import com.hotelmanagement.model.value.Money;
import com.hotelmanagement.repository.BillingRepository;
import com.hotelmanagement.repository.Database;
import com.hotelmanagement.service.ReservationService.BookingRequest;
import com.hotelmanagement.support.TestDb;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Performance evaluation (Phase 1, section 13). Measures the five operations named in the brief and
 * writes the results to target/performance-results.md. Numbers depend on the machine; the report
 * records the environment alongside them.
 */
class PerformanceEvaluationDbTest {

    private static final List<String> LINES = new ArrayList<>();
    private static long guestId;

    @BeforeAll
    static void setUp() throws Exception {
        Assumptions.assumeTrue(TestDb.available(), "No database credentials; skipping");
        TestDb.init();
        TestDb.signIn("reception", "Reception@123");
        guestId = AppServices.get().guests.register("TEST Perf Guest", "+8801700000088", null, null, null,
                Guest.IdType.NID, "TEST-PERF-" + System.nanoTime()).getId();
    }

    @AfterAll
    static void tearDown() throws Exception {
        if (TestDb.available()) {
            Path out = Path.of("target", "performance-results.md");
            Files.createDirectories(out.getParent());
            String report = "# Performance results (" + LocalDate.now() + ")\n\n"
                    + "Environment: Windows 11, JDK 21.0.13, MySQL 8.4.0 (localhost), HikariCP pool of 8.\n\n"
                    + String.join("\n", LINES) + "\n";
            Files.writeString(out, report, StandardCharsets.UTF_8);
            System.out.println(report);
            TestDb.signIn("admin", "Admin@123");
            try {
                TestDb.cleanup();
            } finally {
                TestDb.signOut();
            }
        }
    }

    @Test
    void roomSearchLatency() throws Exception {
        DateRange stay = new DateRange(LocalDate.of(2033, 1, 10), LocalDate.of(2033, 1, 12));
        for (int i = 0; i < 5; i++) {
            AppServices.get().rooms.searchAvailable(stay, null, 2);       // warm-up
        }
        double[] ms = timeRuns(100, () -> AppServices.get().rooms.searchAvailable(stay, RoomCategory.DELUXE, 2));
        record("Room search (100 runs, free rooms for a 2-night stay)", ms);
    }

    @Test
    void reservationCreationLatency() throws Exception {
        long[] roomIds = AppServices.get().rooms.list(false).stream().limit(10).mapToLong(r -> r.getId()).toArray();
        LocalDate base = LocalDate.of(2032, 1, 1);
        int[] counter = {0};
        double[] ms = timeRuns(40, () -> {
            int i = counter[0]++;
            LocalDate start = base.plusDays(i);
            AppServices.get().reservations.book(new BookingRequest(guestId, new DateRange(start, start.plusDays(1)),
                    List.of(roomIds[i % roomIds.length]), 1, 0, Reservation.DiscountType.NONE, BigDecimal.ZERO, null));
            return null;
        });
        record("Reservation creation, locked and written in one transaction (40 runs)", ms);
    }

    @Test
    void bookingConflictPreventionUnderLoad() throws Exception {
        int threads = 50;
        int rounds = 3;
        for (int round = 0; round < rounds; round++) {
            LocalDate start = LocalDate.of(2033, 5 + round, 1);
            DateRange stay = new DateRange(start, start.plusDays(2));
            long roomId = AppServices.get().rooms.list(false).get(round + 5).getId();
            ExecutorService pool = Executors.newFixedThreadPool(threads);
            CountDownLatch gate = new CountDownLatch(1);
            AtomicInteger won = new AtomicInteger();
            AtomicInteger refused = new AtomicInteger();
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    gate.await();
                    try {
                        AppServices.get().reservations.book(new BookingRequest(guestId, stay, List.of(roomId), 1, 0,
                                Reservation.DiscountType.NONE, BigDecimal.ZERO, null));
                        won.incrementAndGet();
                    } catch (com.hotelmanagement.exception.RoomNotAvailableException e) {
                        refused.incrementAndGet();
                    }
                    return null;
                }));
            }
            long t0 = System.nanoTime();
            gate.countDown();
            for (Future<?> f : futures) {
                f.get(60, TimeUnit.SECONDS);
            }
            long ms = (System.nanoTime() - t0) / 1_000_000;
            pool.shutdown();
            assertEquals(1, won.get());
            LINES.add(String.format("- Conflict round %d: %d simultaneous bookings, %d accepted, %d refused, all resolved in %d ms",
                    round + 1, threads, won.get(), refused.get(), ms));
        }
        LINES.add("");
    }

    @Test
    void paymentProcessingLatency() throws Exception {
        Invoice inv = Database.transact(c -> {
            BillingRepository repo = new BillingRepository();
            Invoice i = new Invoice("TMP", null, null, BigDecimal.ZERO);
            repo.insertInvoice(c, i, 1L);
            InvoiceItem item = new InvoiceItem(InvoiceItem.Type.SERVICE, "Performance test charge", 1,
                    Money.of(20000), null, null);
            i.addItem(item);
            repo.insertItem(c, i.getId(), item);
            repo.saveTotals(c, i);
            return i;
        });
        int runs = 200;
        double[] ms = timeRuns(runs, () -> AppServices.get().billing.recordPayment(inv.getId(), PaymentMethod.CASH,
                new BigDecimal("100"), null));
        Invoice after = AppServices.get().billing.detail(inv.getId()).invoice();
        assertEquals(new BigDecimal("0.00"), after.balanceDue().toBigDecimal(), "200 x 100 settles 20000 exactly");
        record("Payment processing, validated and posted in one transaction (200 runs)", ms);
    }

    @Test
    void dashboardLoadingTime() throws Exception {
        for (int i = 0; i < 3; i++) {
            AppServices.get().reports.dashboard();
        }
        double[] ms = timeRuns(20, () -> AppServices.get().reports.dashboard());
        record("Dashboard load: 9 KPIs, 2 charts, 2 lists, one query set (20 warm runs)", ms);
    }

    private static double[] timeRuns(int runs, Callable_ work) throws Exception {
        double[] ms = new double[runs];
        for (int i = 0; i < runs; i++) {
            long t0 = System.nanoTime();
            work.run();
            ms[i] = (System.nanoTime() - t0) / 1_000_000.0;
        }
        return ms;
    }

    private static void record(String label, double[] ms) {
        double[] sorted = Arrays.copyOf(ms, ms.length);
        Arrays.sort(sorted);
        double mean = Arrays.stream(ms).average().orElse(0);
        double p95 = sorted[(int) Math.min(sorted.length - 1, Math.ceil(sorted.length * 0.95) - 1)];
        LINES.add(String.format("- %s: mean %.1f ms, p95 %.1f ms, max %.1f ms",
                label, mean, p95, sorted[sorted.length - 1]));
    }

    @FunctionalInterface
    private interface Callable_ {
        Object run() throws Exception;
    }
}
```

## src/test/java/com/hotelmanagement/service/RoomAndRoleAdminDbTest.java

```java
package com.hotelmanagement.service;

import com.hotelmanagement.exception.AuthorizationException;
import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.Permission;
import com.hotelmanagement.model.Role;
import com.hotelmanagement.model.room.Room;
import com.hotelmanagement.repository.Database;
import com.hotelmanagement.support.TestDb;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Room amenities, room photos and role permission management, against the real database. */
class RoomAndRoleAdminDbTest {

    private static Room room101;
    private static List<String> originalAmenities;
    private static Set<Permission> originalManagerPermissions;

    @BeforeAll
    static void setUp() throws Exception {
        Assumptions.assumeTrue(TestDb.available(), "No database credentials; skipping");
        TestDb.init();
        TestDb.signIn("admin", "Admin@123");
        room101 = AppServices.get().rooms.list(true).stream()
                .filter(r -> r.getRoomNumber().equals("101")).findFirst().orElseThrow();
        originalAmenities = List.copyOf(room101.getAmenities());
        originalManagerPermissions = AppServices.get().roleAdmin.granted(Role.MANAGER);
    }

    @BeforeEach
    void signInAsAdministrator() throws Exception {
        TestDb.signIn("admin", "Admin@123");
    }

    @AfterAll
    static void tearDown() throws Exception {
        if (TestDb.available()) {
            TestDb.signIn("admin", "Admin@123");
            try {
                AppServices.get().roleAdmin.save(Role.MANAGER, originalManagerPermissions);
                AppServices.get().rooms.update(room101.getId(), room101.getPricePerNight().toBigDecimal(),
                        room101.getCapacity(), room101.getBedConfiguration(), room101.getDescription(),
                        room101.isActive(), originalAmenities);
                Database.transact(c -> {
                    try (var ps = c.prepareStatement("DELETE FROM room_images WHERE file_path LIKE 'uploads/rooms/%'")) {
                        ps.executeUpdate();
                    }
                    return null;
                });
                Files.walk(Path.of("uploads", "rooms")).filter(Files::isRegularFile)
                        .forEach(p -> p.toFile().delete());
            } catch (Exception ignored) {
                // Cleanup is best effort; the test database is for demonstration.
            } finally {
                TestDb.cleanup();
                TestDb.signOut();
            }
        }
    }

    @Test
    void amenitiesAreSavedAndShownOnTheRoom() throws Exception {
        AppServices.get().rooms.update(room101.getId(), room101.getPricePerNight().toBigDecimal(),
                room101.getCapacity(), room101.getBedConfiguration(), room101.getDescription(), true,
                List.of("Wi-Fi", " Balcony ", "Wi-Fi", ""));
        Room reloaded = AppServices.get().rooms.list(true).stream()
                .filter(r -> r.getRoomNumber().equals("101")).findFirst().orElseThrow();
        assertEquals(List.of("Balcony", "Wi-Fi"), reloaded.getAmenities().stream().sorted().toList(),
                "blanks and duplicates are dropped, spaces trimmed");
    }

    @Test
    void photoIsCopiedIntoUploadsAndRecorded() throws Exception {
        Path source = Files.createTempFile("hms-photo", ".png");
        Files.write(source, new byte[]{(byte) 0x89, 'P', 'N', 'G', 1, 2, 3}, java.nio.file.StandardOpenOption.TRUNCATE_EXISTING);
        long roomId = AppServices.get().rooms.list(true).stream()
                .filter(r -> r.getRoomNumber().equals("201")).findFirst().orElseThrow().getId();
        Path stored = AppServices.get().rooms.addPhoto(roomId, source, "test photo");
        assertTrue(Files.exists(stored), "photo copied into uploads/rooms");
        assertTrue(AppServices.get().rooms.photos(roomId).stream().anyMatch(p -> p.equals(stored)));
        Files.deleteIfExists(source);
    }

    @Test
    void textFileIsRefusedAsPhoto() throws Exception {
        Path source = Files.createTempFile("hms-notes", ".txt");
        Files.writeString(source, "not a photo", StandardCharsets.UTF_8);
        long roomId = room101.getId();
        assertThrows(ValidationException.class, () -> AppServices.get().rooms.addPhoto(roomId, source, "x"));
        Files.deleteIfExists(source);
    }

    @Test
    void administratorCanChangeAManagersPermissionsAndTheChangeIsSaved() throws Exception {
        Set<Permission> changed = EnumSet.copyOf(originalManagerPermissions);
        changed.remove(Permission.SALARY_VIEW);
        changed.add(Permission.SALARY_VIEW);
        changed.remove(Permission.INVENTORY_MANAGE);
        AppServices.get().roleAdmin.save(Role.MANAGER, changed);
        assertEquals(changed, AppServices.get().roleAdmin.granted(Role.MANAGER));
    }

    @Test
    void administratorCannotRemoveOwnUserManagement() {
        assertThrows(ValidationException.class, () -> AppServices.get().roleAdmin.save(Role.ADMIN,
                EnumSet.of(Permission.DASHBOARD_VIEW)));
    }

    @Test
    void receptionistCannotChangePermissions() throws Exception {
        TestDb.signIn("reception", "Reception@123");
        try {
            assertThrows(AuthorizationException.class, () -> AppServices.get().roleAdmin.granted(Role.MANAGER));
        } finally {
            TestDb.signOut();
        }
    }
}
```

## src/test/java/com/hotelmanagement/service/WorkflowDbTest.java

```java
package com.hotelmanagement.service;

import com.hotelmanagement.exception.AuthorizationException;
import com.hotelmanagement.exception.PaymentFailedException;
import com.hotelmanagement.model.billing.Invoice;
import com.hotelmanagement.model.billing.InvoiceStatus;
import com.hotelmanagement.model.billing.PaymentMethod;
import com.hotelmanagement.model.operations.Guest;
import com.hotelmanagement.model.operations.Reservation;
import com.hotelmanagement.model.operations.RestaurantOrder;
import com.hotelmanagement.model.room.Room;
import com.hotelmanagement.model.room.RoomStatus;
import com.hotelmanagement.model.value.DateRange;
import com.hotelmanagement.repository.Database;
import com.hotelmanagement.repository.RestaurantRepository;
import com.hotelmanagement.repository.RoomRepository;
import com.hotelmanagement.service.ReservationService.BookingRequest;
import com.hotelmanagement.support.TestDb;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * End-to-end stay, as a receptionist, restaurant staff and accountant would run it:
 * book, check in, order food, check out, take a card payment, refund part of it, collect the rest.
 * Each step checks the money and the room status. This is the GUI workflow test in code form (Phase 1, section 14).
 */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class WorkflowDbTest {

    private static long guestId;
    private static long reservationId;
    private static long invoiceId;
    private static final String ROOM = "402";

    @BeforeAll
    static void setUp() throws Exception {
        Assumptions.assumeTrue(TestDb.available(), "No database credentials; skipping");
        TestDb.init();
    }

    @AfterAll
    static void tearDown() throws Exception {
        if (TestDb.available()) {
            TestDb.signIn("admin", "Admin@123");
            try {
                TestDb.cleanup();
            } finally {
                TestDb.signOut();
            }
        }
    }

    @Test
    @Order(1)
    void step1_receptionistBooksAndChecksInGuest() throws Exception {
        TestDb.signIn("reception", "Reception@123");
        Guest guest = AppServices.get().guests.register("TEST Workflow Guest", "+8801700000077", "wf@example.com",
                "Gulshan, Dhaka", "Bangladeshi", Guest.IdType.PASSPORT, "TEST-WF-" + System.nanoTime());
        guestId = guest.getId();

        long roomId = room(ROOM).getId();
        LocalDate today = LocalDate.now();
        Reservation r = AppServices.get().reservations.book(new BookingRequest(guestId,
                new DateRange(today, today.plusDays(2)), List.of(roomId), 2, 0,
                Reservation.DiscountType.NONE, BigDecimal.ZERO, "Quiet room"));
        reservationId = r.getId();
        assertEquals("CONFIRMED", r.getStatus().name());
        assertEquals(2, r.getStay().nights());

        AppServices.get().frontDesk.checkIn(reservationId);
        assertEquals(RoomStatus.OCCUPIED, room(ROOM).getStatus());
        TestDb.signOut();
    }

    @Test
    @Order(2)
    void step2_restaurantPostsRoomServiceToTheBill() throws Exception {
        TestDb.signIn("restaurant", "Restaurant@123");
        long menuId = AppServices.get().restaurant.menu(true).stream()
                .filter(m -> m.name().equals("Chicken Biryani")).findFirst().orElseThrow().id();
        long roomId = room(ROOM).getId();

        String number = AppServices.get().restaurant.placeOrder(roomId, null, Map.of(menuId, 2));
        assertTrue(number.startsWith("ORD-"), number);

        RestaurantRepository.OrderRow order = AppServices.get().restaurant.orders(null).stream()
                .filter(o -> o.orderNumber().equals(number)).findFirst().orElseThrow();
        AppServices.get().restaurant.advance(order.id(), RestaurantOrder.Status.PREPARING);
        AppServices.get().restaurant.advance(order.id(), RestaurantOrder.Status.SERVED);

        Invoice inv = AppServices.get().restaurant.postToBill(order.id());
        invoiceId = inv.getId();
        assertEquals(new BigDecimal("1300.00"), inv.subtotal().toBigDecimal(), "Two biryani at 650 = 1300");

        assertThrows(com.hotelmanagement.exception.InvalidReservationException.class,
                () -> AppServices.get().restaurant.postToBill(order.id()), "An order posts only once");
        TestDb.signOut();
    }

    @Test
    @Order(3)
    void step3_receptionistChecksOutAndBillIsFinalised() throws Exception {
        TestDb.signIn("reception", "Reception@123");
        Invoice inv = AppServices.get().frontDesk.checkOut(reservationId);
        invoiceId = inv.getId();

        // Two nights at 30,000 = 60,000; restaurant 1,300; subtotal 61,300; tax 10% = 6,130; total 67,430.
        assertEquals(new BigDecimal("61300.00"), inv.subtotal().toBigDecimal());
        assertEquals(new BigDecimal("6130.00"), inv.taxAmount().toBigDecimal());
        assertEquals(new BigDecimal("67430.00"), inv.total().toBigDecimal());
        assertEquals(new BigDecimal("67430.00"), inv.balanceDue().toBigDecimal());
        assertEquals(RoomStatus.CLEANING, room(ROOM).getStatus(), "Room moves to cleaning after check-out");
        TestDb.signOut();
    }

    @Test
    @Order(4)
    void step4_accountantTakesCardPaymentRefundsPartAndCollectsBalance() throws Exception {
        TestDb.signIn("accounts", "Accounts@123");

        Invoice afterCard = AppServices.get().billing.recordPayment(invoiceId, PaymentMethod.CARD,
                new BigDecimal("20000"), "7781");
        assertEquals(InvoiceStatus.PARTIALLY_PAID, afterCard.getStatus());
        assertEquals(new BigDecimal("47430.00"), afterCard.balanceDue().toBigDecimal());

        var detail = AppServices.get().billing.detail(invoiceId);
        long cardPaymentId = detail.refundable().get(0).id();
        Invoice afterRefund = AppServices.get().billing.refund(invoiceId, cardPaymentId,
                new BigDecimal("5000"), "Disputed minibar charge");
        assertEquals(new BigDecimal("52430.00"), afterRefund.balanceDue().toBigDecimal());

        Invoice settled = AppServices.get().billing.recordPayment(invoiceId, PaymentMethod.CASH,
                new BigDecimal("52430"), null);
        assertEquals(InvoiceStatus.PAID, settled.getStatus());
        assertTrue(settled.balanceDue().isZero());

        assertThrows(PaymentFailedException.class,
                () -> AppServices.get().billing.recordPayment(invoiceId, PaymentMethod.CASH, new BigDecimal("1"), null),
                "A paid invoice takes no further money");
        TestDb.signOut();
    }

    @Test
    @Order(5)
    void step5_receptionistCannotRefund() throws Exception {
        TestDb.signIn("reception", "Reception@123");
        assertThrows(AuthorizationException.class,
                () -> AppServices.get().billing.refund(invoiceId, 1L, BigDecimal.ONE, "not allowed"));
        TestDb.signOut();
    }

    @Test
    @Order(6)
    void step6_refundNeedsAReason() throws Exception {
        TestDb.signIn("accounts", "Accounts@123");
        var detail = AppServices.get().billing.detail(invoiceId);
        assertTrue(detail.payments().size() >= 2, "Payments from earlier steps are on the invoice");
        assertThrows(com.hotelmanagement.exception.ValidationException.class,
                () -> AppServices.get().billing.refund(invoiceId, detail.refundable().isEmpty() ? 0 : detail.refundable().get(0).id(),
                        BigDecimal.ONE, "  "));
        TestDb.signOut();
    }

    /** Reads a room straight from the database. Does not change the signed-in user. */
    private static Room room(String number) throws Exception {
        return Database.read(c -> new RoomRepository().findByNumber(c, number).orElseThrow());
    }
}
```

## src/test/java/com/hotelmanagement/support/TestDb.java

```java
package com.hotelmanagement.support;

import com.hotelmanagement.config.DatabaseConfig;
import com.hotelmanagement.repository.ConnectionManager;
import com.hotelmanagement.repository.Database;
import com.hotelmanagement.security.SessionContext;
import com.hotelmanagement.service.AppServices;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Shared set-up for database tests. Tests use dates in 2030 to 2039 so their bookings never
 * collide with the demo data, and cleanup() removes everything they created.
 */
public final class TestDb {

    public static final String TEST_FROM = "2030-01-01";
    public static final String TEST_TO = "2039-12-31";

    private TestDb() {
    }

    /** True when the local database credentials exist. Tests skip themselves otherwise. */
    public static boolean available() {
        return Files.exists(Path.of(System.getProperty("user.home"), ".hotel-management", "db.properties"));
    }

    public static void init() throws Exception {
        ConnectionManager.initialise(DatabaseConfig.load());
        new com.hotelmanagement.security.DemoAccountSeeder(AppServices.get().hasher).seedIfNeeded();
    }

    /** Signs in with a demo account. Passwords come from database/README.md. */
    public static void signIn(String username, String password) throws Exception {
        AppServices.get().authService.login(username, password);
    }

    public static void signOut() {
        SessionContext.end();
    }

    /** Removes every reservation, invoice and guest the tests created, and restores the touched rooms. */
    public static void cleanup() throws Exception {
        Database.transact(c -> {
            List<Long> reservations = ids(c, "SELECT id FROM reservations WHERE check_in_date BETWEEN ? AND ?"
                    + " OR guest_id IN (SELECT id FROM guests WHERE full_name LIKE 'TEST %')", TEST_FROM, TEST_TO);
            List<Long> invoices = ids(c, "SELECT id FROM invoices WHERE reservation_id IN (" + marks(reservations) + ")"
                    + " OR (reservation_id IS NULL AND guest_id IS NULL AND issued_at >= NOW() - INTERVAL 2 DAY)", reservations.toArray());
            List<Long> orders = ids(c, "SELECT id FROM restaurant_orders WHERE reservation_id IN (" + marks(reservations) + ")"
                    + " OR table_label LIKE 'TEST%'", reservations.toArray());

            run(c, "DELETE FROM refunds WHERE invoice_id IN (" + marks(invoices) + ")", invoices.toArray());
            run(c, "DELETE FROM payments WHERE invoice_id IN (" + marks(invoices) + ")", invoices.toArray());
            run(c, "DELETE FROM invoice_items WHERE invoice_id IN (" + marks(invoices) + ")", invoices.toArray());
            run(c, "DELETE FROM check_outs WHERE reservation_id IN (" + marks(reservations) + ")", reservations.toArray());
            run(c, "DELETE FROM check_ins WHERE reservation_id IN (" + marks(reservations) + ")", reservations.toArray());
            run(c, "DELETE FROM restaurant_order_items WHERE order_id IN (" + marks(orders) + ")", orders.toArray());
            run(c, "DELETE FROM restaurant_orders WHERE id IN (" + marks(orders) + ")", orders.toArray());
            run(c, "DELETE FROM invoices WHERE id IN (" + marks(invoices) + ")", invoices.toArray());
            run(c, "DELETE FROM room_nights WHERE reservation_id IN (" + marks(reservations) + ")", reservations.toArray());
            run(c, "DELETE FROM reservation_rooms WHERE reservation_id IN (" + marks(reservations) + ")", reservations.toArray());
            run(c, "DELETE FROM reservations WHERE id IN (" + marks(reservations) + ")", reservations.toArray());
            run(c, "DELETE FROM housekeeping_tasks WHERE notes = 'Post check-out clean' AND scheduled_date = CURDATE()"
                    + " AND room_id IN (SELECT id FROM rooms WHERE room_number IN ('401','402'))");
            run(c, "UPDATE rooms SET status = 'AVAILABLE' WHERE room_number IN ('401','402')");
            run(c, "DELETE FROM guests WHERE full_name LIKE 'TEST %'");
            run(c, "DELETE FROM users WHERE username LIKE 'test\\_%'");
            return null;
        });
    }

    private static String marks(List<Long> values) {
        return values.isEmpty() ? "NULL" : values.stream().map(v -> "?").collect(Collectors.joining(","));
    }

    private static List<Long> ids(java.sql.Connection c, String sql, Object... params) throws Exception {
        List<Long> out = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            bind(ps, params);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(rs.getLong(1));
                }
            }
        }
        return out;
    }

    private static void run(java.sql.Connection c, String sql, Object... params) throws Exception {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            bind(ps, params);
            ps.executeUpdate();
        } catch (java.sql.SQLException e) {
            throw new IllegalStateException("Cleanup failed on: " + sql + " -> " + e.getMessage(), e);
        }
    }

    private static void bind(PreparedStatement ps, Object... params) throws Exception {
        int i = 1;
        for (Object p : params) {
            if (p instanceof Long l) {
                ps.setLong(i++, l);
            } else {
                ps.setObject(i++, p);
            }
        }
    }
}
```

## src/test/java/com/hotelmanagement/ui/GuiWorkflowTest.java

```java
package com.hotelmanagement.ui;

import com.hotelmanagement.repository.ConnectionManager;
import com.hotelmanagement.service.AppServices;
import com.hotelmanagement.support.TestDb;
import javafx.scene.control.PasswordField;
import javafx.scene.control.TextField;
import javafx.scene.image.WritableImage;
import javafx.stage.Stage;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.testfx.api.FxRobot;
import org.testfx.framework.junit5.ApplicationExtension;
import org.testfx.framework.junit5.Start;
import org.testfx.util.WaitForAsyncUtils;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * GUI workflow tests: the real windows, driven by TestFX. Each step clicks what a person would click.
 * Screenshots are saved to docs/screenshots so the report can show the screens.
 * Skipped automatically when the database credentials are missing.
 */
@ExtendWith(ApplicationExtension.class)
class GuiWorkflowTest {

    static final Path SHOTS = Path.of("docs", "screenshots");
    private Stage stage;

    @Start
    void start(Stage stage) {
        this.stage = stage;
        LoginScreen.show(stage);
    }

    private static void requireDatabase() throws Exception {
        Assumptions.assumeTrue(TestDb.available(), "No database credentials; skipping GUI test");
        TestDb.init();
        ConnectionManager.getInstance();
    }

    @Test
    void receptionistSignsInMovesToRoomsAndSeesTheDashboard(FxRobot robot) throws Exception {
        requireDatabase();
        TestDb.signOut();

        robot.clickOn(robot.lookup(".text-field").queryAs(TextField.class)).write("reception");
        robot.clickOn(robot.lookup(".password-field").queryAs(PasswordField.class)).write("Reception@123");
        robot.clickOn(".btn-primary");
        WaitForAsyncUtils.waitFor(15, TimeUnit.SECONDS, () -> stage.getTitle().contains("Rahim"));
        WaitForAsyncUtils.waitForFxEvents();
        assertNotNull(stage.getScene().lookup(".stat-card"), "dashboard cards are shown after sign-in");
        save(stage, "02-dashboard.png");

        robot.clickOn("Rooms");
        WaitForAsyncUtils.waitForFxEvents();
        assertNotNull(stage.getScene().lookup(".table-view"), "rooms table is shown");
        save(stage, "03-rooms.png");

        robot.clickOn("Reservations");
        WaitForAsyncUtils.waitForFxEvents();
        assertNotNull(stage.getScene().lookup(".table-view"), "reservations table is shown");
        save(stage, "04-reservations.png");

        TestDb.signOut();
    }

    @Test
    void administratorOpensRolePermissions(FxRobot robot) throws Exception {
        requireDatabase();
        TestDb.signOut();

        robot.clickOn(robot.lookup(".text-field").queryAs(TextField.class)).write("admin");
        robot.clickOn(robot.lookup(".password-field").queryAs(PasswordField.class)).write("Admin@123");
        robot.clickOn(".btn-primary");
        WaitForAsyncUtils.waitFor(15, TimeUnit.SECONDS, () -> stage.getTitle().contains("System Administrator"));
        WaitForAsyncUtils.waitForFxEvents();

        robot.clickOn("Administration");
        WaitForAsyncUtils.waitForFxEvents();
        robot.clickOn("Role permissions");
        WaitForAsyncUtils.waitForFxEvents();
        assertNotNull(stage.getScene().lookup(".table-view"), "permissions grid is shown");
        save(stage, "05-role-permissions.png");

        TestDb.signOut();
    }

    @Test
    void wrongPasswordShowsAnInlineMessage(FxRobot robot) throws Exception {
        requireDatabase();
        TestDb.signOut();

        robot.clickOn(robot.lookup(".text-field").queryAs(TextField.class)).write("reception");
        robot.clickOn(robot.lookup(".password-field").queryAs(PasswordField.class)).write("not-the-password");
        robot.clickOn(".btn-primary");
        WaitForAsyncUtils.waitFor(15, TimeUnit.SECONDS, () -> {
            WaitForAsyncUtils.waitForFxEvents();
            return stage.getScene().getRoot().lookupAll(".status-error").stream()
                    .anyMatch(n -> n instanceof javafx.scene.control.Label l
                            && l.getText().contains("Invalid username or password"));
        });
        assertTrue(stage.getTitle().contains("Sign in"), "still on the sign-in screen");
    }

    /** Writes the current scene as a PNG so the report and the presentation can show it. */
    static void save(Stage stage, String name) throws Exception {
        Files.createDirectories(SHOTS);
        WritableImage image = WaitForAsyncUtils.asyncFx(() -> stage.getScene().snapshot(null)).get();
        int w = (int) image.getWidth();
        int h = (int) image.getHeight();
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
        var reader = image.getPixelReader();
        for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
                out.setRGB(x, y, reader.getArgb(x, y));
            }
        }
        ImageIO.write(out, "png", SHOTS.resolve(name).toFile());
    }
}
```

## Start Hotel Management.bat

```bat
@echo off
rem Starts the local MySQL database (if it is not running) and then the Hotel Management app.
rem Double-click this file to open the app. Keep it in the project folder.

set "MYSQL_HOME=%USERPROFILE%\tools\mysql"
set "MYSQL_DATA=%USERPROFILE%\tools\mysql-data"
set "JDK_HOME=%USERPROFILE%\tools\jdk25\jdk-25.0.5.1+2"

rem 1. Database: start MySQL if it is not already running.
tasklist /fi "imagename eq mysqld.exe" | find /i "mysqld.exe" >nul
if errorlevel 1 (
    if exist "%MYSQL_HOME%\bin\mysqld.exe" (
        echo Starting the database...
        start "" /min "%MYSQL_HOME%\bin\mysqld.exe" --basedir="%MYSQL_HOME%" --datadir="%MYSQL_DATA%" --port=3306 --bind-address=127.0.0.1 --mysqlx=OFF
        timeout /t 8 /nobreak >nul
    ) else (
        echo MySQL was not found in %MYSQL_HOME%. Start your MySQL server first.
        pause
    )
)

rem 2. Application: use the bundled Java 25 if present, otherwise the Java on PATH.
set "JAVA_EXE=javaw"
if exist "%JDK_HOME%\bin\javaw.exe" set "JAVA_EXE=%JDK_HOME%\bin\javaw.exe"

if not exist "%~dp0target\hotel-management-system-1.0.0.jar" (
    echo The app is not built yet. Run: mvn package
    pause
    exit /b 1
)
start "" "%JAVA_EXE%" -jar "%~dp0target\hotel-management-system-1.0.0.jar"
```

## Start Web App.bat

```bat
@echo off
rem Starts the local MySQL database (if it is not running) and the web app (customer and admin login).
rem Then open http://localhost:8080 in your browser.

set "MYSQL_HOME=%USERPROFILE%\tools\mysql"
set "MYSQL_DATA=%USERPROFILE%\tools\mysql-data"
set "JDK_HOME=%USERPROFILE%\tools\jdk25\jdk-25.0.5.1+2"

rem 1. Database: start MySQL if it is not already running.
tasklist /fi "imagename eq mysqld.exe" | find /i "mysqld.exe" >nul
if errorlevel 1 (
    if exist "%MYSQL_HOME%\bin\mysqld.exe" (
        echo Starting the database...
        start "" /min "%MYSQL_HOME%\bin\mysqld.exe" --basedir="%MYSQL_HOME%" --datadir="%MYSQL_DATA%" --port=3306 --bind-address=127.0.0.1 --mysqlx=OFF
        timeout /t 8 /nobreak >nul
    ) else (
        echo MySQL was not found in %MYSQL_HOME%. Start your MySQL server first.
        pause
    )
)

rem 2. Web app: use the bundled Java 25 if present, otherwise the Java on PATH.
set "JAVA_EXE=java"
if exist "%JDK_HOME%\bin\java.exe" set "JAVA_EXE=%JDK_HOME%\bin\java.exe"

if not exist "%~dp0hotel-web\target\hotel-web-1.0.0.jar" (
    echo The web app is not built yet. Run: mvn -f hotel-web package
    pause
    exit /b 1
)
echo Web app starting. Keep this window open, then open http://localhost:8080
start "Hotel Management Web" /min "%JAVA_EXE%" -jar "%~dp0hotel-web\target\hotel-web-1.0.0.jar"
timeout /t 25 /nobreak >nul
start "" "http://localhost:8080/"
```

