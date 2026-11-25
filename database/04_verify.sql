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
