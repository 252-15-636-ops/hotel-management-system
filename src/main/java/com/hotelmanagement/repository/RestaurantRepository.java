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
