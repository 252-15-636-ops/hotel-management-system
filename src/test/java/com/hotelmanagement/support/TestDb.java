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
