package com.hotelmanagement.repository;

import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.operations.HousekeepingTask;
import com.hotelmanagement.model.operations.MaintenanceRequest;

import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Housekeeping tasks and maintenance requests. */
public final class HousekeepingRepository {

    /** Row for the task table. */
    public record TaskRow(long id, String roomNumber, String taskType, String status,
                          String assignedTo, java.time.LocalDate scheduledDate, String notes) {
    }

    /** Row for the maintenance table. */
    public record MaintenanceRow(long id, String roomNumber, String priority, String status,
                                 String description, LocalDateTime createdAt) {
    }

    public List<TaskRow> listTasks(Connection c, String statusFilter, Long employeeId) throws SQLException {
        String sql = """
                SELECT t.id, rm.room_number, t.task_type, t.status, e.full_name AS assignee,
                       t.scheduled_date, t.notes
                  FROM housekeeping_tasks t
                  JOIN rooms rm ON rm.id = t.room_id
                  LEFT JOIN employees e ON e.id = t.assigned_employee_id
                 WHERE (? IS NULL OR t.status = ?)
                   AND (? IS NULL OR t.assigned_employee_id = ?)
                 ORDER BY FIELD(t.status, 'IN_PROGRESS','PENDING','DONE','CANCELLED'), t.scheduled_date, rm.room_number
                """;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, statusFilter);
            ps.setString(2, statusFilter);
            ps.setObject(3, employeeId);
            ps.setObject(4, employeeId);
            List<TaskRow> rows = new ArrayList<>();
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    rows.add(new TaskRow(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4),
                            rs.getString(5), rs.getDate(6).toLocalDate(), rs.getString(7)));
                }
            }
            return rows;
        }
    }

    public long insertTask(Connection c, long roomId, HousekeepingTask.Type type, java.time.LocalDate date,
                           Long employeeId, String notes, long createdBy) throws SQLException {
        String sql = """
                INSERT INTO housekeeping_tasks (room_id, task_type, status, scheduled_date,
                                                assigned_employee_id, notes, created_by)
                VALUES (?, ?, 'PENDING', ?, ?, ?, ?)
                """;
        try (PreparedStatement ps = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, roomId);
            ps.setString(2, type.name());
            ps.setDate(3, Date.valueOf(date));
            ps.setObject(4, employeeId);
            ps.setString(5, notes);
            ps.setLong(6, createdBy);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                keys.next();
                return keys.getLong(1);
            }
        }
    }

    public Optional<HousekeepingTask> findTask(Connection c, long id) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT id, room_id, task_type, scheduled_date, assigned_employee_id, status, started_at, completed_at, notes "
                        + "FROM housekeeping_tasks WHERE id = ?")) {
            ps.setLong(1, id);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return Optional.empty();
                }
                HousekeepingTask t = new HousekeepingTask(rs.getLong("room_id"),
                        HousekeepingTask.Type.valueOf(rs.getString("task_type")), rs.getDate("scheduled_date").toLocalDate());
                t.setId(rs.getLong("id"));
                t.assignTo(Database.longOrNull(rs, "assigned_employee_id"));
                t.restoreStatus(HousekeepingTask.Status.valueOf(rs.getString("status")));
                t.setNotes(rs.getString("notes"));
                return Optional.of(t);
            }
        }
    }

    public void saveTask(Connection c, HousekeepingTask t, LocalDateTime startedAt, LocalDateTime completedAt)
            throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "UPDATE housekeeping_tasks SET status = ?, assigned_employee_id = ?, started_at = ?, completed_at = ? WHERE id = ?")) {
            ps.setString(1, t.getStatus().name());
            ps.setObject(2, t.getAssignedEmployeeId());
            ps.setTimestamp(3, startedAt == null ? null : Timestamp.valueOf(startedAt));
            ps.setTimestamp(4, completedAt == null ? null : Timestamp.valueOf(completedAt));
            ps.setLong(5, t.getId());
            ps.executeUpdate();
        }
    }

    /** Employee id linked to a login account, or empty when the user has no staff record. */
    public Optional<Long> employeeIdForUser(Connection c, long userId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT id FROM employees WHERE user_id = ?")) {
            ps.setLong(1, userId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(rs.getLong(1)) : Optional.empty();
            }
        }
    }

    public List<MaintenanceRow> listMaintenance(Connection c, boolean openOnly) throws SQLException {
        String sql = """
                SELECT m.id, rm.room_number, m.priority, m.status, m.description, m.created_at
                  FROM maintenance_requests m JOIN rooms rm ON rm.id = m.room_id
                 WHERE ? = 0 OR m.status <> 'RESOLVED'
                 ORDER BY FIELD(m.priority, 'URGENT','HIGH','MEDIUM','LOW'), m.created_at DESC
                """;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, openOnly ? 1 : 0);
            List<MaintenanceRow> rows = new ArrayList<>();
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    rows.add(new MaintenanceRow(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4),
                            rs.getString(5), rs.getTimestamp(6).toLocalDateTime()));
                }
            }
            return rows;
        }
    }

    public long insertMaintenance(Connection c, long roomId, MaintenanceRequest m, long reportedBy) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO maintenance_requests (room_id, reported_by, priority, description, status) VALUES (?, ?, ?, ?, 'OPEN')",
                Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, roomId);
            ps.setLong(2, reportedBy);
            ps.setString(3, m.getPriority().name());
            ps.setString(4, m.getDescription());
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                keys.next();
                return keys.getLong(1);
            }
        }
    }

    public void updateMaintenanceStatus(Connection c, long id, String status) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "UPDATE maintenance_requests SET status = ?, resolved_at = CASE WHEN ? = 'RESOLVED' THEN NOW() ELSE NULL END WHERE id = ?")) {
            ps.setString(1, status);
            ps.setString(2, status);
            ps.setLong(3, id);
            ps.executeUpdate();
        }
    }

    /** Room id and status for a maintenance request (used to take the room out of service). */
    public Optional<Long> roomIdForMaintenance(Connection c, long requestId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT room_id FROM maintenance_requests WHERE id = ?")) {
            ps.setLong(1, requestId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(rs.getLong(1)) : Optional.empty();
            }
        }
    }

    /** True when the room has an open URGENT or HIGH maintenance request. */
    public boolean hasOpenSeriousFault(Connection c, long roomId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("""
                SELECT COUNT(*) FROM maintenance_requests
                 WHERE room_id = ? AND status <> 'RESOLVED' AND priority IN ('URGENT','HIGH')
                """)) {
            ps.setLong(1, roomId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1) > 0;
            }
        }
    }

    /** Creates a MaintenanceRequest model from its row (used by the service for validation and mapping). */
    public static MaintenanceRequest toModel(long roomId, String priority, String description) throws ValidationException {
        return new MaintenanceRequest(roomId, MaintenanceRequest.Priority.valueOf(priority), description);
    }
}
