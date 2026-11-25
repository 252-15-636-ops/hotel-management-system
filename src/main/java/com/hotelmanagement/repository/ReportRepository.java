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
