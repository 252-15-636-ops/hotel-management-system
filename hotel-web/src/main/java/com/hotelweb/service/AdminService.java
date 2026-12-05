package com.hotelweb.service;

import com.hotelweb.service.CustomerService.BookingException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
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

    public String fullNameFor(String username) {
        return jdbc.queryForObject("SELECT COALESCE(full_name, username) FROM users WHERE username = ?", String.class, username);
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

    /**
     * Numbers for the generic dashboard (roles without their own page). The page shows only the cards
     * that the role's permissions allow, so the numbers here are not shown to everyone.
     */
    public Map<String, Object> genericDashboard() {
        Map<String, Object> m = new java.util.LinkedHashMap<>(managerDashboard());
        m.put("checked_in", count("SELECT COUNT(*) FROM reservations WHERE status = 'CHECKED_IN'"));
        m.put("users_active", count("SELECT COUNT(*) FROM users WHERE active = 1"));
        m.put("roles_count", count("SELECT COUNT(*) FROM roles"));
        return m;
    }

    // ---- role dashboards (manager, receptionist, accountant) ---------------------------------
    // Every query below uses fixed SQL text. Nothing from the user goes into the SQL.

    private static final String THIS_MONTH = "DATE_FORMAT(paid_at, '%Y-%m') = DATE_FORMAT(CURDATE(), '%Y-%m')";
    private static final String TODAY = "DATE(paid_at) = CURDATE()";

    /** Manager: occupancy, room status, arrivals and departures today, pending bookings and collected money. */
    public Map<String, Object> managerDashboard() {
        Map<String, Object> m = new java.util.LinkedHashMap<>();
        Map<String, Object> rooms = jdbc.queryForMap("""
                SELECT COUNT(*) AS total,
                       COALESCE(SUM(status = 'AVAILABLE'), 0) AS available,
                       COALESCE(SUM(status IN ('OCCUPIED','RESERVED')), 0) AS booked,
                       COALESCE(SUM(status = 'MAINTENANCE'), 0) AS maintenance
                  FROM rooms WHERE active = 1
                """);
        long total = number(rooms.get("total"));
        long booked = number(rooms.get("booked"));
        m.put("occupancy", total == 0 ? 0 : Math.round(booked * 100.0 / total));
        m.put("available_rooms", rooms.get("available"));
        m.put("booked_rooms", rooms.get("booked"));
        m.put("maintenance_rooms", rooms.get("maintenance"));
        m.put("arrivals_today", count("SELECT COUNT(*) FROM reservations WHERE status = 'CONFIRMED' AND check_in_date = CURDATE()"));
        m.put("departures_today", count("SELECT COUNT(*) FROM reservations WHERE status = 'CHECKED_IN' AND check_out_date = CURDATE()"));
        m.put("pending_count", count("SELECT COUNT(*) FROM reservations WHERE status = 'PENDING'"));
        m.put("collected_today", money("SELECT COALESCE(SUM(amount), 0) FROM payments WHERE status = 'COMPLETED' AND " + TODAY));
        m.put("collected_month", money("SELECT COALESCE(SUM(amount), 0) FROM payments WHERE status = 'COMPLETED' AND " + THIS_MONTH));
        m.put("by_method", jdbc.queryForList(
                "SELECT method, COALESCE(SUM(amount), 0) AS amount FROM payments WHERE status = 'COMPLETED' AND "
                        + THIS_MONTH + " GROUP BY method ORDER BY amount DESC"));
        m.put("pending_list", reservations("PENDING").stream().limit(10).toList());
        return m;
    }

    /** Receptionist: arrivals, departures, checked-in guests and rooms available now. */
    public Map<String, Object> receptionDashboard() {
        Map<String, Object> m = new java.util.LinkedHashMap<>();
        m.put("arrivals_today", count("SELECT COUNT(*) FROM reservations WHERE status = 'CONFIRMED' AND check_in_date = CURDATE()"));
        m.put("departures_today", count("SELECT COUNT(*) FROM reservations WHERE status = 'CHECKED_IN' AND check_out_date = CURDATE()"));
        m.put("checked_in", count("SELECT COUNT(*) FROM reservations WHERE status = 'CHECKED_IN'"));
        m.put("available_now", count("SELECT COUNT(*) FROM rooms WHERE active = 1 AND status = 'AVAILABLE'"));
        m.put("pending_count", count("SELECT COUNT(*) FROM reservations WHERE status = 'PENDING'"));
        m.put("arrivals_list", reservationsWhere("r.status = 'CONFIRMED' AND r.check_in_date = CURDATE()"));
        m.put("departures_list", reservationsWhere("r.status = 'CHECKED_IN' AND r.check_out_date = CURDATE()"));
        m.put("available_list", jdbc.queryForList("""
                SELECT rm.room_number, rt.name AS category, rm.capacity, rm.price_per_night
                  FROM rooms rm JOIN room_types rt ON rt.id = rm.room_type_id
                 WHERE rm.active = 1 AND rm.status = 'AVAILABLE' ORDER BY rm.room_number
                """));
        return m;
    }

    /** Accountant: money collected, invoices still owed, failed payments and the latest activity. */
    public Map<String, Object> accountantDashboard() {
        Map<String, Object> m = new java.util.LinkedHashMap<>();
        m.put("collected_today", money("SELECT COALESCE(SUM(amount), 0) FROM payments WHERE status = 'COMPLETED' AND " + TODAY));
        m.put("collected_month", money("SELECT COALESCE(SUM(amount), 0) FROM payments WHERE status = 'COMPLETED' AND " + THIS_MONTH));
        m.put("collected_total", totalRevenue());
        m.put("unpaid_invoices", count("SELECT COUNT(*) FROM invoices WHERE status IN ('OPEN','PARTIALLY_PAID')"));
        m.put("balance_owed", money("SELECT COALESCE(SUM(balance_due), 0) FROM invoices WHERE status IN ('OPEN','PARTIALLY_PAID')"));
        m.put("failed_payments", count("SELECT COUNT(*) FROM payments WHERE status = 'FAILED'"));
        m.put("latest_payments", payments().stream().limit(10).toList());
        m.put("balance_list", jdbc.queryForList("""
                SELECT i.invoice_number, r.confirmation_number, g.full_name AS guest,
                       i.total_amount, i.paid_amount, i.balance_due, i.status
                  FROM invoices i
                  LEFT JOIN reservations r ON r.id = i.reservation_id
                  LEFT JOIN guests g ON g.id = i.guest_id OR g.id = r.guest_id
                 WHERE i.status IN ('OPEN','PARTIALLY_PAID')
                 ORDER BY i.balance_due DESC LIMIT 50
                """));
        return m;
    }

    private long count(String sql) {
        Long n = jdbc.queryForObject(sql, Long.class);
        return n == null ? 0 : n;
    }

    private BigDecimal money(String sql) {
        BigDecimal v = jdbc.queryForObject(sql, BigDecimal.class);
        return v == null ? BigDecimal.ZERO : v;
    }

    private static long number(Object value) {
        return value instanceof Number n ? n.longValue() : 0;
    }

    /** Reservation rows (same columns as reservations()) for a fixed WHERE condition. */
    private List<Map<String, Object>> reservationsWhere(String condition) {
        return jdbc.queryForList("""
                SELECT r.id, r.confirmation_number, g.full_name AS guest, r.check_in_date, r.check_out_date, r.status,
                       (SELECT GROUP_CONCAT(rm.room_number ORDER BY rm.room_number SEPARATOR ', ')
                          FROM reservation_rooms rr JOIN rooms rm ON rm.id = rr.room_id WHERE rr.reservation_id = r.id) AS rooms
                  FROM reservations r JOIN guests g ON g.id = r.guest_id
                 """ + " WHERE " + condition + " ORDER BY r.id LIMIT 50");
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

    /** Room list with optional search (number or type name), status, room type code and floor. */
    public List<Map<String, Object>> rooms(String q, String status, String type, Integer floor) {
        StringBuilder sql = new StringBuilder("""
                SELECT r.id, r.room_number, r.floor, rt.code AS type_code, rt.name AS category, r.capacity,
                       r.bed_configuration, r.price_per_night, r.status, r.active, r.description
                  FROM rooms r JOIN room_types rt ON rt.id = r.room_type_id WHERE 1 = 1
                """);
        List<Object> params = new java.util.ArrayList<>();
        if (q != null && !q.isBlank()) {
            sql.append(" AND (r.room_number LIKE ? OR rt.name LIKE ?)");
            params.add("%" + q.trim() + "%");
            params.add("%" + q.trim() + "%");
        }
        if (status != null && !status.isBlank()) {
            sql.append(" AND r.status = ?");
            params.add(status);
        }
        if (type != null && !type.isBlank()) {
            sql.append(" AND rt.code = ?");
            params.add(type);
        }
        if (floor != null) {
            sql.append(" AND r.floor = ?");
            params.add(floor);
        }
        sql.append(" ORDER BY r.room_number");
        return jdbc.queryForList(sql.toString(), params.toArray());
    }

    public Map<String, Object> roomDetail(long id) {
        return jdbc.queryForMap("""
                SELECT r.id, r.room_number, r.floor, rt.code AS type_code, rt.name AS type_name, r.capacity,
                       r.bed_configuration, r.price_per_night, r.status, r.active, r.description
                  FROM rooms r JOIN room_types rt ON rt.id = r.room_type_id WHERE r.id = ?
                """, id);
    }

    /**
     * One row per day for the next {@code days} days, starting today (hotel date).
     * state is: checkin, checkout, booked or free. A check-in or check-out day is marked even if it is not a booked night.
     */
    public List<Map<String, Object>> roomCalendar(long roomId, LocalDate from, int days) {
        LocalDate to = from.plusDays(days - 1L);
        Map<LocalDate, String> booked = new java.util.HashMap<>();
        for (Map<String, Object> row : jdbc.queryForList("""
                SELECT rn.stay_date, r.confirmation_number
                  FROM room_nights rn JOIN reservations r ON r.id = rn.reservation_id
                 WHERE rn.room_id = ? AND rn.stay_date BETWEEN ? AND ?
                """, roomId, from, to)) {
            booked.put(((java.sql.Date) row.get("stay_date")).toLocalDate(), (String) row.get("confirmation_number"));
        }
        java.util.Set<LocalDate> checkIns = new java.util.HashSet<>();
        java.util.Set<LocalDate> checkOuts = new java.util.HashSet<>();
        for (Map<String, Object> row : jdbc.queryForList("""
                SELECT r.check_in_date, r.check_out_date
                  FROM reservation_rooms rr JOIN reservations r ON r.id = rr.reservation_id
                 WHERE rr.room_id = ? AND r.status NOT IN ('CANCELLED','NO_SHOW')
                   AND (r.check_in_date BETWEEN ? AND ? OR r.check_out_date BETWEEN ? AND ?)
                """, roomId, from, to, from, to)) {
            checkIns.add(((java.sql.Date) row.get("check_in_date")).toLocalDate());
            checkOuts.add(((java.sql.Date) row.get("check_out_date")).toLocalDate());
        }
        List<Map<String, Object>> out = new java.util.ArrayList<>();
        for (LocalDate d = from; !d.isAfter(to); d = d.plusDays(1)) {
            String state = checkIns.contains(d) ? "checkin" : checkOuts.contains(d) ? "checkout" : booked.containsKey(d) ? "booked" : "free";
            Map<String, Object> day = new java.util.LinkedHashMap<>();
            day.put("date", d);
            day.put("day", d.getDayOfMonth());
            day.put("weekday", d.getDayOfWeek().getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.ENGLISH));
            day.put("state", state);
            day.put("booking", booked.get(d));
            out.add(day);
        }
        return out;
    }

    /** The guest in the room right now (status CHECKED_IN), or null. */
    public Map<String, Object> currentGuest(long roomId) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT r.id, r.confirmation_number, g.full_name, g.phone, r.check_in_date, r.check_out_date
                  FROM reservation_rooms rr
                  JOIN reservations r ON r.id = rr.reservation_id
                  JOIN guests g ON g.id = r.guest_id
                 WHERE rr.room_id = ? AND r.status = 'CHECKED_IN'
                 LIMIT 1
                """, roomId);
        return rows.isEmpty() ? null : rows.get(0);
    }

    /** Future or current bookings for the room, earliest first. */
    public List<Map<String, Object>> upcomingBookings(long roomId) {
        return jdbc.queryForList("""
                SELECT r.id, r.confirmation_number, g.full_name AS guest, r.check_in_date, r.check_out_date, r.status
                  FROM reservation_rooms rr
                  JOIN reservations r ON r.id = rr.reservation_id
                  JOIN guests g ON g.id = r.guest_id
                 WHERE rr.room_id = ? AND r.check_out_date >= CURDATE()
                   AND r.status IN ('PENDING','CONFIRMED','CHECKED_IN')
                 ORDER BY r.check_in_date, r.id LIMIT 20
                """, roomId);
    }

    /** Number of bookings and revenue for the room. Revenue = nightly rate x nights, for bookings that were not cancelled. */
    public Map<String, Object> roomHistory(long roomId) {
        return jdbc.queryForMap("""
                SELECT COUNT(DISTINCT r.id) AS bookings,
                       COALESCE(SUM(rr.nightly_rate * DATEDIFF(r.check_out_date, r.check_in_date)), 0) AS revenue
                  FROM reservation_rooms rr
                  JOIN reservations r ON r.id = rr.reservation_id
                 WHERE rr.room_id = ? AND r.status IN ('CONFIRMED','CHECKED_IN','CHECKED_OUT')
                """, roomId);
    }

    /** Recent housekeeping tasks for the room (empty if none). */
    public List<Map<String, Object>> housekeeping(long roomId) {
        return jdbc.queryForList("""
                SELECT task_type, status, scheduled_date, completed_at, notes
                  FROM housekeeping_tasks WHERE room_id = ? ORDER BY scheduled_date DESC, id DESC LIMIT 10
                """, roomId);
    }

    /** Maintenance requests that are not resolved yet. */
    public List<Map<String, Object>> openMaintenance(long roomId) {
        return jdbc.queryForList("""
                SELECT priority, status, description, created_at
                  FROM maintenance_requests WHERE room_id = ? AND status <> 'RESOLVED' ORDER BY created_at DESC
                """, roomId);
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
        return users(search, null);
    }

    /** Users matching a search (username, full name or email) and optionally one role code. */
    public List<Map<String, Object>> users(String search, String roleCode) {
        String like = search == null || search.isBlank() ? null : "%" + search.trim() + "%";
        String role = roleCode == null || roleCode.isBlank() ? null : roleCode;
        return jdbc.queryForList("""
                SELECT u.id, u.username, u.full_name, u.email, r.code AS role_code, r.name AS role, u.active,
                       u.last_login_at, u.created_at
                  FROM users u JOIN roles r ON r.id = u.role_id
                 WHERE (? IS NULL OR u.username LIKE ? OR u.full_name LIKE ? OR u.email LIKE ?)
                   AND (? IS NULL OR r.code = ?)
                 ORDER BY u.created_at DESC, u.id DESC
                """, like, like, like, like, role, role);
    }

    public Map<String, Object> user(long id) {
        return jdbc.queryForMap("""
                SELECT u.id, u.username, u.full_name, u.email, r.code AS role_code, r.name AS role, u.active,
                       u.last_login_at, u.created_at, u.must_change_password
                  FROM users u JOIN roles r ON r.id = u.role_id WHERE u.id = ?
                """, id);
    }

    @Transactional
    public void setUserActive(long adminId, long userId, boolean active) {
        if (adminId == userId && !active) {
            throw new BookingException("You cannot block your own account");
        }
        Map<String, Object> u = user(userId);
        jdbc.update("UPDATE users SET active = ?, failed_attempts = 0, locked_until = NULL WHERE id = ?", active, userId);
        audit(adminId, active ? "USER_UNBLOCKED" : "USER_BLOCKED", "users", userId, "username=" + u.get("username"));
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
        checkNewPassword(next, confirm);
        jdbc.update("UPDATE users SET password_hash = ?, must_change_password = 0 WHERE id = ?", encoder.encode(next), adminId);
        audit(adminId, "PASSWORD_CHANGED", "users", adminId, "own password changed");
    }

    /** The password rule used everywhere in the portal: at least 8 characters, with a letter and a digit. */
    static void checkNewPassword(String next, String confirm) {
        if (next == null || !next.equals(confirm)) {
            throw new BookingException("The new passwords do not match");
        }
        if (next.length() < 8 || !next.matches(".*[A-Za-z].*") || !next.matches(".*\\d.*")) {
            throw new BookingException("The new password must be at least 8 characters with a letter and a digit");
        }
    }

    // ---- audit log -----------------------------------------------------------------------------

    /** Writes one row to audit_logs (append-only). Never put passwords or hashes in the detail text. */
    public void audit(long adminId, String action, String entityType, long entityId, String detail) {
        jdbc.update("""
                INSERT INTO audit_logs (user_id, username_snapshot, action, entity_type, entity_id, detail)
                VALUES (?, (SELECT username FROM users WHERE id = ?), ?, ?, ?, ?)
                """, adminId, adminId, action, entityType, entityId, detail);
    }

    // ---- roles and web permissions -------------------------------------------------------------

    /** Built-in roles: ADMIN and CUSTOMER cannot be renamed or deleted. */
    static final java.util.Set<String> PROTECTED_ROLES = java.util.Set.of("ADMIN", "CUSTOMER");

    /** Roles the desktop application knows. They cannot be deleted, or the desktop app would lose them. */
    static final java.util.Set<String> DESKTOP_ROLES = java.util.Set.of(
            "ADMIN", "MANAGER", "RECEPTIONIST", "ACCOUNTANT", "HOUSEKEEPING", "RESTAURANT", "CUSTOMER");

    private static final java.util.regex.Pattern ROLE_CODE = java.util.regex.Pattern.compile("[A-Z][A-Z_]{2,29}");

    public List<Map<String, Object>> roles() {
        return jdbc.queryForList("""
                SELECT r.id, r.code, r.name, r.description,
                       (SELECT COUNT(*) FROM users u WHERE u.role_id = r.id) AS users,
                       (SELECT COUNT(*) FROM role_permissions rp JOIN permissions p ON p.id = rp.permission_id
                         WHERE rp.role_id = r.id AND LEFT(p.code, 4) = 'WEB_') AS web_permissions
                  FROM roles r ORDER BY r.id
                """);
    }

    public Map<String, Object> role(long id) {
        return jdbc.queryForMap("SELECT id, code, name, description FROM roles WHERE id = ?", id);
    }

    /** All web permissions, in a fixed order. */
    public List<Map<String, Object>> webPermissions() {
        return jdbc.queryForList("SELECT id, code, description FROM permissions WHERE LEFT(code, 4) = 'WEB_' ORDER BY code");
    }

    public java.util.Set<String> rolePermissionCodes(long roleId) {
        return new java.util.TreeSet<>(jdbc.queryForList("""
                SELECT p.code FROM role_permissions rp JOIN permissions p ON p.id = rp.permission_id
                 WHERE rp.role_id = ? AND LEFT(p.code, 4) = 'WEB_'
                """, String.class, roleId));
    }

    public boolean isProtectedRole(String code) {
        return PROTECTED_ROLES.contains(code);
    }

    /** Only roles the desktop application does not know (custom roles) can be deleted. */
    public boolean isDeletableRole(String code) {
        return !DESKTOP_ROLES.contains(code);
    }

    @Transactional
    public void createRole(long adminId, String code, String name, String description, java.util.Collection<String> permissions) {
        String c = code == null ? "" : code.trim().toUpperCase(java.util.Locale.ROOT).replace(' ', '_');
        if (!ROLE_CODE.matcher(c).matches()) {
            throw new BookingException("Role code: 3 to 30 capital letters or underscores, starting with a letter (for example SUPERVISOR)");
        }
        if (name == null || name.isBlank()) {
            throw new BookingException("Role name is required");
        }
        Long exists = jdbc.queryForObject("SELECT COUNT(*) FROM roles WHERE code = ?", Long.class, c);
        if (exists != null && exists > 0) {
            throw new BookingException("A role with code " + c + " already exists");
        }
        jdbc.update("INSERT INTO roles (code, name, description) VALUES (?, ?, ?)", c, name.trim(), blankToNull(description));
        long id = jdbc.queryForObject("SELECT id FROM roles WHERE code = ?", Long.class, c);
        setWebPermissions(id, c, permissions);
        audit(adminId, "ROLE_CREATED", "roles", id, "code=" + c + "; name=" + name.trim() + "; permissions=" + String.join(",", rolePermissionCodes(id)));
    }

    @Transactional
    public void updateRole(long adminId, long id, String name, String description, java.util.Collection<String> permissions) {
        Map<String, Object> before = role(id);
        String code = (String) before.get("code");
        if (name == null || name.isBlank()) {
            throw new BookingException("Role name is required");
        }
        if (PROTECTED_ROLES.contains(code) && !name.trim().equals(before.get("name"))) {
            throw new BookingException("The built-in role " + code + " cannot be renamed");
        }
        java.util.Set<String> oldPerms = rolePermissionCodes(id);
        jdbc.update("UPDATE roles SET name = ?, description = ? WHERE id = ?", name.trim(), blankToNull(description), id);
        setWebPermissions(id, code, permissions);
        audit(adminId, "ROLE_UPDATED", "roles", id, "code=" + code + "; name=" + name.trim()
                + "; permissions before=[" + String.join(",", oldPerms) + "] after=[" + String.join(",", rolePermissionCodes(id)) + "]");
    }

    @Transactional
    public void deleteRole(long adminId, long id) {
        Map<String, Object> r = role(id);
        String code = (String) r.get("code");
        if (DESKTOP_ROLES.contains(code)) {
            throw new BookingException("The built-in role " + code + " cannot be deleted");
        }
        Long users = jdbc.queryForObject("SELECT COUNT(*) FROM users WHERE role_id = ?", Long.class, id);
        if (users != null && users > 0) {
            throw new BookingException("This role is used by " + users + " user(s). Move them to another role first.");
        }
        jdbc.update("DELETE FROM role_permissions WHERE role_id = ?", id);
        jdbc.update("DELETE FROM roles WHERE id = ?", id);
        audit(adminId, "ROLE_DELETED", "roles", id, "code=" + code + "; name=" + r.get("name"));
    }

    /**
     * Replaces the role's web permissions. Desktop permissions are not touched.
     * The administrator role always gets every web permission. The customer role never gets any.
     */
    private void setWebPermissions(long roleId, String code, java.util.Collection<String> requested) {
        java.util.Set<String> wanted = new java.util.TreeSet<>(requested == null ? java.util.List.of() : requested);
        List<String> allowed = jdbc.queryForList("SELECT code FROM permissions WHERE LEFT(code, 4) = 'WEB_'", String.class);
        if (!allowed.containsAll(wanted)) {
            throw new BookingException("Unknown permission chosen");
        }
        if ("ADMIN".equals(code)) {
            wanted = new java.util.TreeSet<>(allowed);
        }
        if ("CUSTOMER".equals(code) && !wanted.isEmpty()) {
            throw new BookingException("The customer role cannot have staff permissions");
        }
        jdbc.update("""
                DELETE rp FROM role_permissions rp JOIN permissions p ON p.id = rp.permission_id
                 WHERE rp.role_id = ? AND LEFT(p.code, 4) = 'WEB_'
                """, roleId);
        for (String perm : wanted) {
            jdbc.update("INSERT INTO role_permissions (role_id, permission_id) SELECT ?, id FROM permissions WHERE code = ?", roleId, perm);
        }
    }

    public List<Map<String, Object>> roleOptions() {
        return jdbc.queryForList("SELECT code, name FROM roles ORDER BY name");
    }

    /** Display name of the user's role (for example "Receptionist"), shown in the sidebar. */
    public String roleNameFor(String username) {
        return jdbc.queryForObject("SELECT r.name FROM users u JOIN roles r ON r.id = u.role_id WHERE u.username = ?", String.class, username);
    }

    /** True if the user must change the password before using the portal. */
    public boolean mustChangePassword(String username) {
        Boolean flag = jdbc.queryForObject("SELECT must_change_password FROM users WHERE username = ?", Boolean.class, username);
        return Boolean.TRUE.equals(flag);
    }

    // ---- user management ----------------------------------------------------------------------

    @Transactional
    public long createUser(long adminId, String username, String fullName, String email, String roleCode,
                           String password, String confirm) {
        String u = username == null ? "" : username.trim();
        if (!u.matches("[A-Za-z0-9._-]{3,50}")) {
            throw new BookingException("Username: 3 to 50 letters, numbers, dots, dashes or underscores");
        }
        if (fullName == null || fullName.isBlank()) {
            throw new BookingException("Full name is required");
        }
        String mail = blankToNull(email);
        if (mail != null && !mail.matches("[^@\\s]+@[^@\\s]+\\.[^@\\s]+")) {
            throw new BookingException("Enter a valid email address");
        }
        Long roleId = roleIdFor(roleCode);
        if (roleId == null) {
            throw new BookingException("Choose a role");
        }
        if (countWhere("users", "username = ?", u) > 0) {
            throw new BookingException("The username " + u + " is already taken");
        }
        if (mail != null && countWhere("users", "email = ?", mail) > 0) {
            throw new BookingException("The email " + mail + " is already used by another user");
        }
        checkNewPassword(password, confirm);
        jdbc.update("""
                INSERT INTO users (username, password_hash, full_name, email, role_id, active, must_change_password)
                VALUES (?, ?, ?, ?, ?, 1, 1)
                """, u, encoder.encode(password), fullName.trim(), mail, roleId);
        long id = jdbc.queryForObject("SELECT id FROM users WHERE username = ?", Long.class, u);
        audit(adminId, "USER_CREATED", "users", id, "username=" + u + "; role=" + roleCode + "; must change password at first sign-in");
        return id;
    }

    @Transactional
    public void changeUserRole(long adminId, long userId, String roleCode) {
        Long roleId = roleIdFor(roleCode);
        if (roleId == null) {
            throw new BookingException("Choose a role");
        }
        Map<String, Object> u = user(userId);
        String oldRole = (String) u.get("role_code");
        if (adminId == userId && "ADMIN".equals(oldRole) && !"ADMIN".equals(roleCode)) {
            throw new BookingException("You cannot remove your own administrator role");
        }
        jdbc.update("UPDATE users SET role_id = ? WHERE id = ?", roleId, userId);
        audit(adminId, "USER_ROLE_CHANGED", "users", userId, "username=" + u.get("username") + "; role " + oldRole + " -> " + roleCode);
    }

    @Transactional
    public void resetPassword(long adminId, long userId, String password, String confirm) {
        checkNewPassword(password, confirm);
        Map<String, Object> u = user(userId);
        jdbc.update("UPDATE users SET password_hash = ?, must_change_password = 1, failed_attempts = 0, locked_until = NULL WHERE id = ?",
                encoder.encode(password), userId);
        audit(adminId, "USER_PASSWORD_RESET", "users", userId, "username=" + u.get("username") + "; user must change password at next sign-in");
    }

    private Long roleIdFor(String roleCode) {
        if (roleCode == null || roleCode.isBlank()) {
            return null;
        }
        List<Long> ids = jdbc.queryForList("SELECT id FROM roles WHERE code = ?", Long.class, roleCode);
        return ids.isEmpty() ? null : ids.get(0);
    }

    private long countWhere(String table, String where, Object value) {
        Long n = jdbc.queryForObject("SELECT COUNT(*) FROM " + table + " WHERE " + where, Long.class, value);
        return n == null ? 0 : n;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
