-- 05_roles_permissions.sql
-- Web portal permissions, stored in the same permissions and role_permissions tables the desktop app uses.
--   * Desktop code ignores WEB_ codes; the web portal ignores desktop codes. Neither removes the other's permissions.
--   * Gives the built-in roles the same web access they had before (see the table at the end).
--   * Adds users.must_change_password (set when an administrator resets a password).
-- Safe to run more than once. Run after 01 to 04, as root:
--   mysql -u root -p hotel_management < 05_roles_permissions.sql

-- 1. Web permissions
INSERT IGNORE INTO permissions (code, description) VALUES
    ('WEB_DASHBOARD',        'Web portal: see the staff dashboard'),
    ('WEB_ROOMS_VIEW',       'Web portal: view rooms and room details'),
    ('WEB_ROOMS_EDIT',       'Web portal: add, edit, set availability and remove rooms'),
    ('WEB_RESERVATIONS',     'Web portal: view and change reservations'),
    ('WEB_PAYMENTS',         'Web portal: view payments, charts and export'),
    ('WEB_ROOM_TYPES',       'Web portal: manage room types and prices'),
    ('WEB_USERS',            'Web portal: manage users, roles of users and passwords'),
    ('WEB_HOTEL',            'Web portal: edit hotel information'),
    ('WEB_ROLES',            'Web portal: manage roles and their web permissions');

-- 2. Administrator: every web permission
INSERT IGNORE INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p ON LEFT(p.code, 4) = 'WEB_'
 WHERE r.code = 'ADMIN';

-- 3. Manager
INSERT IGNORE INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p
    ON p.code IN ('WEB_DASHBOARD','WEB_ROOMS_VIEW','WEB_ROOMS_EDIT','WEB_RESERVATIONS','WEB_PAYMENTS','WEB_ROOM_TYPES')
 WHERE r.code = 'MANAGER';

-- 4. Receptionist
INSERT IGNORE INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p
    ON p.code IN ('WEB_DASHBOARD','WEB_ROOMS_VIEW','WEB_RESERVATIONS')
 WHERE r.code = 'RECEPTIONIST';

-- 5. Accountant
INSERT IGNORE INTO role_permissions (role_id, permission_id)
SELECT r.id, p.id FROM roles r JOIN permissions p
    ON p.code IN ('WEB_DASHBOARD','WEB_PAYMENTS')
 WHERE r.code = 'ACCOUNTANT';

-- 6. Users must change a password that an administrator set (idempotent column add)
SET @col_exists = (SELECT COUNT(*) FROM information_schema.columns
                    WHERE table_schema = DATABASE() AND table_name = 'users' AND column_name = 'must_change_password');
SET @sql = IF(@col_exists = 0,
              'ALTER TABLE users ADD COLUMN must_change_password TINYINT(1) NOT NULL DEFAULT 0',
              'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- Result (web access):
--   ADMIN        all WEB_ permissions (also enforced by the application)
--   MANAGER      dashboard, rooms view and edit, reservations, payments, room types
--   RECEPTIONIST dashboard, rooms view, reservations
--   ACCOUNTANT   dashboard, payments
--   HOUSEKEEPING, RESTAURANT, CUSTOMER  no web permissions (they cannot sign in to the staff portal)
