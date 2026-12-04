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
