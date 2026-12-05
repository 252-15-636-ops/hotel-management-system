-- 06_reporting_indexes.sql
-- Indexes for the payment charts and filters in the web admin portal.
-- Safe to run more than once: each index is created only if it does not exist yet.
-- Run after 01 to 05, as root:  mysql -u root -p hotel_management < 06_reporting_indexes.sql

-- Payments by status and date (charts: completed vs failed; daily and monthly totals)
SET @idx_exists = (SELECT COUNT(*) FROM information_schema.statistics
                    WHERE table_schema = DATABASE() AND table_name = 'payments' AND index_name = 'idx_payments_status_paid');
SET @sql = IF(@idx_exists = 0, 'CREATE INDEX idx_payments_status_paid ON payments (status, paid_at)', 'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- Payments by method and date (chart: payments by method)
SET @idx_exists = (SELECT COUNT(*) FROM information_schema.statistics
                    WHERE table_schema = DATABASE() AND table_name = 'payments' AND index_name = 'idx_payments_method_paid');
SET @sql = IF(@idx_exists = 0, 'CREATE INDEX idx_payments_method_paid ON payments (method, paid_at)', 'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

-- Invoices by status (accountant: invoices not fully paid)
SET @idx_exists = (SELECT COUNT(*) FROM information_schema.statistics
                    WHERE table_schema = DATABASE() AND table_name = 'invoices' AND index_name = 'idx_invoices_status');
SET @sql = IF(@idx_exists = 0, 'CREATE INDEX idx_invoices_status ON invoices (status)', 'SELECT 1');
PREPARE stmt FROM @sql;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;
