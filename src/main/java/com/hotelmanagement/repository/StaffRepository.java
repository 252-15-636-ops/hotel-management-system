package com.hotelmanagement.repository;

import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.operations.Employee;
import com.hotelmanagement.model.value.Money;

import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/** Employees, attendance, leave and performance. Salary is read only by roles with SALARY_VIEW. */
public final class StaffRepository {

    /** Employee row. Salary is null when the caller lacks SALARY_VIEW. */
    public record EmployeeRow(long id, String name, String department, String designation,
                              Money salary, LocalDate joinedOn, String status) {
    }

    /** Pending or decided leave request. */
    public record LeaveRow(long id, String employee, String type, LocalDate start, LocalDate end,
                           String status, String reason) {
    }

    public List<EmployeeRow> listEmployees(Connection c, boolean includeSalary) throws SQLException {
        String sql = """
                SELECT e.id, e.full_name, d.name, e.designation, e.monthly_salary, e.joined_on, e.status
                  FROM employees e JOIN departments d ON d.id = e.department_id
                 ORDER BY d.name, e.full_name
                """;
        List<EmployeeRow> rows = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                Money salary = includeSalary ? Money.of(rs.getBigDecimal(5)) : null;
                rows.add(new EmployeeRow(rs.getLong(1), rs.getString(2), rs.getString(3), rs.getString(4),
                        salary, rs.getDate(6).toLocalDate(), rs.getString(7)));
            }
        }
        return rows;
    }

    public long insertEmployee(Connection c, Employee e, long departmentId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("""
                INSERT INTO employees (user_id, department_id, full_name, designation, monthly_salary, joined_on, status)
                VALUES (?, ?, ?, ?, ?, ?, 'ACTIVE')
                """, Statement.RETURN_GENERATED_KEYS)) {
            ps.setObject(1, e.getUserId());
            ps.setLong(2, departmentId);
            ps.setString(3, e.getFullName());
            ps.setString(4, e.getDesignation());
            ps.setBigDecimal(5, e.getMonthlySalary().toBigDecimal());
            ps.setDate(6, Date.valueOf(e.getJoinedOn()));
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                keys.next();
                return keys.getLong(1);
            }
        }
    }

    public long departmentId(Connection c, String name) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT id FROM departments WHERE name = ?")) {
            ps.setString(1, name);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getLong(1);
            }
        }
    }

    public List<String> departmentNames(Connection c) throws SQLException {
        List<String> names = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement("SELECT name FROM departments ORDER BY name");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                names.add(rs.getString(1));
            }
        }
        return names;
    }

    /** Creates or replaces today's attendance for an employee (one row per day, enforced by a unique key). */
    public void upsertAttendance(Connection c, long employeeId, LocalDate day, String status) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("""
                INSERT INTO attendance (employee_id, work_date, check_in_time, status)
                VALUES (?, ?, CASE WHEN ? IN ('PRESENT','LATE') THEN NOW() ELSE NULL END, ?)
                ON DUPLICATE KEY UPDATE status = VALUES(status),
                       check_in_time = VALUES(check_in_time)
                """)) {
            ps.setLong(1, employeeId);
            ps.setDate(2, Date.valueOf(day));
            ps.setString(3, status);
            ps.setString(4, status);
            ps.executeUpdate();
        }
    }

    /** Attendance counts for a day: status to count. */
    public List<String> attendanceFor(Connection c, LocalDate day) throws SQLException {
        List<String> lines = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement("""
                SELECT e.full_name, COALESCE(a.status, 'NOT MARKED')
                  FROM employees e LEFT JOIN attendance a ON a.employee_id = e.id AND a.work_date = ?
                 ORDER BY e.full_name
                """)) {
            ps.setDate(1, Date.valueOf(day));
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    lines.add(rs.getString(1) + "|" + rs.getString(2));
                }
            }
        }
        return lines;
    }

    public long insertLeave(Connection c, long employeeId, String type, LocalDate start, LocalDate end, String reason)
            throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO leaves (employee_id, leave_type, start_date, end_date, reason) VALUES (?, ?, ?, ?, ?)",
                Statement.RETURN_GENERATED_KEYS)) {
            ps.setLong(1, employeeId);
            ps.setString(2, type);
            ps.setDate(3, Date.valueOf(start));
            ps.setDate(4, Date.valueOf(end));
            ps.setString(5, reason);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                keys.next();
                return keys.getLong(1);
            }
        }
    }

    public List<LeaveRow> listLeaves(Connection c, String status) throws SQLException {
        String sql = """
                SELECT l.id, e.full_name, l.leave_type, l.start_date, l.end_date, l.status, l.reason
                  FROM leaves l JOIN employees e ON e.id = l.employee_id
                 WHERE (? IS NULL OR l.status = ?)
                 ORDER BY l.start_date DESC
                """;
        List<LeaveRow> rows = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, status);
            ps.setString(2, status);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    rows.add(new LeaveRow(rs.getLong(1), rs.getString(2), rs.getString(3),
                            rs.getDate(4).toLocalDate(), rs.getDate(5).toLocalDate(), rs.getString(6), rs.getString(7)));
                }
            }
        }
        return rows;
    }

    public void decideLeave(Connection c, long leaveId, String status, long decidedBy) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "UPDATE leaves SET status = ?, decided_by = ?, decided_at = NOW() WHERE id = ? AND status = 'PENDING'")) {
            ps.setString(1, status);
            ps.setLong(2, decidedBy);
            ps.setLong(3, leaveId);
            ps.executeUpdate();
        }
    }

    public void insertPerformance(Connection c, long employeeId, LocalDate start, LocalDate end, double score,
                                  String comment, long recordedBy) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("""
                INSERT INTO staff_performance (employee_id, period_start, period_end, score, comment, recorded_by)
                VALUES (?, ?, ?, ?, ?, ?)
                """)) {
            ps.setLong(1, employeeId);
            ps.setDate(2, Date.valueOf(start));
            ps.setDate(3, Date.valueOf(end));
            ps.setBigDecimal(4, java.math.BigDecimal.valueOf(score));
            ps.setString(5, comment);
            ps.setLong(6, recordedBy);
            ps.executeUpdate();
        }
    }
}
