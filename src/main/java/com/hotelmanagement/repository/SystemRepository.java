package com.hotelmanagement.repository;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Audit log, hotel settings and notifications. The audit table is append-only (database triggers). */
public final class SystemRepository {

    /** Audit row for the audit screen. */
    public record AuditRow(LocalDateTime at, String user, String action, String entityType, Long entityId, String detail) {
    }

    public void audit(Connection c, Long userId, String username, String action, String entityType,
                      Long entityId, String detail) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("""
                INSERT INTO audit_logs (user_id, username_snapshot, action, entity_type, entity_id, detail)
                VALUES (?, ?, ?, ?, ?, ?)
                """)) {
            ps.setObject(1, userId);
            ps.setString(2, username == null ? "system" : username);
            ps.setString(3, action);
            ps.setString(4, entityType);
            ps.setObject(5, entityId);
            ps.setString(6, detail == null ? null : (detail.length() > 1000 ? detail.substring(0, 1000) : detail));
            ps.executeUpdate();
        }
    }

    public List<AuditRow> recentAudit(Connection c, int limit) throws SQLException {
        List<AuditRow> rows = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement("""
                SELECT created_at, username_snapshot, action, entity_type, entity_id, detail
                  FROM audit_logs ORDER BY created_at DESC, id DESC LIMIT ?
                """)) {
            ps.setInt(1, limit);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    rows.add(new AuditRow(rs.getTimestamp(1).toLocalDateTime(), rs.getString(2), rs.getString(3),
                            rs.getString(4), Database.longOrNull(rs, 5), rs.getString(6)));
                }
            }
        }
        return rows;
    }

    public Map<String, String> settings(Connection c) throws SQLException {
        Map<String, String> map = new LinkedHashMap<>();
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT setting_key, setting_value FROM hotel_settings ORDER BY setting_key");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                map.put(rs.getString(1), rs.getString(2));
            }
        }
        return map;
    }

    public void saveSetting(Connection c, String key, String value, long userId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "UPDATE hotel_settings SET setting_value = ?, updated_by = ? WHERE setting_key = ?")) {
            ps.setString(1, value);
            ps.setLong(2, userId);
            ps.setString(3, key);
            ps.executeUpdate();
        }
    }

    public void notify(Connection c, Long userId, String title, String message) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO notifications (user_id, title, message) VALUES (?, ?, ?)")) {
            ps.setObject(1, userId);
            ps.setString(2, title);
            ps.setString(3, message);
            ps.executeUpdate();
        }
    }

    /** Unread notifications for a user, plus broadcasts (user_id IS NULL). */
    public List<String> unread(Connection c, long userId) throws SQLException {
        List<String> lines = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement("""
                SELECT id, title, message FROM notifications
                 WHERE is_read = 0 AND (user_id = ? OR user_id IS NULL)
                 ORDER BY created_at DESC LIMIT 20
                """)) {
            ps.setLong(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    lines.add(rs.getLong(1) + "|" + rs.getString(2) + "|" + rs.getString(3));
                }
            }
        }
        return lines;
    }

    public void markRead(Connection c, long notificationId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("UPDATE notifications SET is_read = 1 WHERE id = ?")) {
            ps.setLong(1, notificationId);
            ps.executeUpdate();
        }
    }
}
