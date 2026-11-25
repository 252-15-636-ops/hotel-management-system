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
