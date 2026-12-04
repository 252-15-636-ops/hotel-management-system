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
