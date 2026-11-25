package com.hotelmanagement.repository;

import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.operations.InventoryItem;
import com.hotelmanagement.model.value.Money;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Inventory items, suppliers and stock movements. */
public final class InventoryRepository {

    /** Row for the inventory table. */
    public record ItemRow(long id, String sku, String name, String category, int quantity,
                          int reorderLevel, String supplier, Money unitCost) {
        public boolean lowStock() {
            return quantity <= reorderLevel;
        }
    }

    public List<ItemRow> listItems(Connection c, boolean lowStockOnly) throws SQLException {
        String sql = """
                SELECT i.id, i.sku, i.name, cat.name, i.quantity_on_hand, i.reorder_level, s.name, i.unit_cost
                  FROM inventory_items i
                  JOIN inventory_categories cat ON cat.id = i.category_id
                  LEFT JOIN suppliers s ON s.id = i.supplier_id
                 WHERE ? = 0 OR i.quantity_on_hand <= i.reorder_level
                 ORDER BY cat.name, i.name
                """;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, lowStockOnly ? 1 : 0);
            List<ItemRow> rows = new ArrayList<>();
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    rows.add(new ItemRow(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4),
                            rs.getInt(5), rs.getInt(6), rs.getString(7), Money.of(rs.getBigDecimal(8))));
                }
            }
            return rows;
        }
    }

    public Optional<InventoryItem> findBySku(Connection c, String sku) throws SQLException, ValidationException {
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT id, sku, name, unit, quantity_on_hand, reorder_level, unit_cost FROM inventory_items WHERE sku = ?")) {
            ps.setString(1, sku);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return Optional.empty();
                }
                InventoryItem item = new InventoryItem(rs.getString(2), rs.getString(3), rs.getString(4),
                        rs.getInt(5), rs.getInt(6), Money.of(rs.getBigDecimal(7)));
                item.setId(rs.getLong(1));
                return Optional.of(item);
            }
        }
    }

    public long insertItem(Connection c, InventoryItem item, long categoryId, Long supplierId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("""
                INSERT INTO inventory_items (sku, name, category_id, unit, quantity_on_hand, reorder_level, unit_cost, supplier_id)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, item.getSku());
            ps.setString(2, item.getName());
            ps.setLong(3, categoryId);
            ps.setString(4, item.getUnit());
            ps.setInt(5, item.getQuantityOnHand());
            ps.setInt(6, item.getReorderLevel());
            ps.setBigDecimal(7, item.getUnitCost().toBigDecimal());
            ps.setObject(8, supplierId);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                keys.next();
                return keys.getLong(1);
            }
        }
    }

    /** Writes the new quantity and records the movement. Both happen in the caller's transaction. */
    public void recordMovement(Connection c, long itemId, int newQuantity, String type, int quantity,
                               String reference, long userId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("UPDATE inventory_items SET quantity_on_hand = ? WHERE id = ?")) {
            ps.setInt(1, newQuantity);
            ps.setLong(2, itemId);
            ps.executeUpdate();
        }
        try (PreparedStatement ps = c.prepareStatement("""
                INSERT INTO stock_transactions (item_id, txn_type, quantity, reference, created_by)
                VALUES (?, ?, ?, ?, ?)
                """)) {
            ps.setLong(1, itemId);
            ps.setString(2, type);
            ps.setInt(3, quantity);
            ps.setString(4, reference);
            ps.setLong(5, userId);
            ps.executeUpdate();
        }
    }

    public long categoryId(Connection c, String name) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT id FROM inventory_categories WHERE name = ?")) {
            ps.setString(1, name);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getLong(1);
            }
        }
    }

    public List<String> categoryNames(Connection c) throws SQLException {
        List<String> names = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement("SELECT name FROM inventory_categories ORDER BY name");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                names.add(rs.getString(1));
            }
        }
        return names;
    }

    public Optional<Long> supplierId(Connection c, String name) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT id FROM suppliers WHERE name = ?")) {
            ps.setString(1, name);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(rs.getLong(1)) : Optional.empty();
            }
        }
    }

    public List<String> supplierNames(Connection c) throws SQLException {
        List<String> names = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement("SELECT name FROM suppliers WHERE active = 1 ORDER BY name");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                names.add(rs.getString(1));
            }
        }
        return names;
    }
}
