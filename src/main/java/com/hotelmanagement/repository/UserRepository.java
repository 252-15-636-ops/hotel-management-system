package com.hotelmanagement.repository;

import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.Permission;
import com.hotelmanagement.model.Role;
import com.hotelmanagement.model.user.User;
import com.hotelmanagement.model.user.UserFactory;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;

/** Users, roles and permissions. All SQL is parameterised (NFR-06). */
public final class UserRepository {

    public Optional<User> findByUsername(Connection c, String username) throws SQLException, ValidationException {
        String sql = """
                SELECT u.id, u.username, u.full_name, u.email, u.password_hash, u.active,
                       u.failed_attempts, u.locked_until, u.last_login_at, u.created_at, r.code AS role_code
                  FROM users u JOIN roles r ON r.id = u.role_id
                 WHERE u.username = ?
                """;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, username);
            try (ResultSet rs = ps.executeQuery()) {
                // A user whose role exists only on the web portal cannot sign in to the desktop app.
                if (!rs.next() || !Role.isKnown(rs.getString("role_code"))) {
                    return Optional.empty();
                }
                User user = map(rs);
                user.setPermissions(loadPermissions(c, user.getRole()));
                return Optional.of(user);
            }
        }
    }

    public List<User> findAll(Connection c) throws SQLException, ValidationException {
        List<User> users = new ArrayList<>();
        String sql = """
                SELECT u.id, u.username, u.full_name, u.email, u.password_hash, u.active,
                       u.failed_attempts, u.locked_until, u.last_login_at, u.created_at, r.code AS role_code
                  FROM users u JOIN roles r ON r.id = u.role_id
                 ORDER BY u.username
                """;
        try (PreparedStatement ps = c.prepareStatement(sql); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                // Users with web-only roles are not shown in the desktop user list.
                if (!Role.isKnown(rs.getString("role_code"))) {
                    continue;
                }
                User user = map(rs);
                user.setPermissions(loadPermissions(c, user.getRole()));
                users.add(user);
            }
        }
        return users;
    }

    /** Inserts a user. The password must already be hashed. Returns the new id. */
    public long insert(Connection c, User user) throws SQLException {
        String sql = """
                INSERT INTO users (username, password_hash, full_name, email, role_id, active)
                VALUES (?, ?, ?, ?, (SELECT id FROM roles WHERE code = ?), ?)
                """;
        try (PreparedStatement ps = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, user.getUsername());
            ps.setString(2, user.getPasswordHash());
            ps.setString(3, user.getFullName());
            ps.setString(4, user.getEmail());
            ps.setString(5, user.getRole().name());
            ps.setBoolean(6, user.isActive());
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                keys.next();
                user.setId(keys.getLong(1));
                return user.getId();
            }
        }
    }

    /** Saves login state after a sign-in attempt: failed count, lock time, last login. */
    public void updateLoginState(Connection c, User user) throws SQLException {
        String sql = "UPDATE users SET failed_attempts = ?, locked_until = ?, last_login_at = ? WHERE id = ?";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setInt(1, user.getFailedAttempts());
            ps.setTimestamp(2, toTimestamp(user.getLockedUntil()));
            ps.setTimestamp(3, toTimestamp(user.getLastLoginAt()));
            ps.setLong(4, user.getId());
            ps.executeUpdate();
        }
    }

    public void updatePasswordHash(Connection c, long userId, String hash) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("UPDATE users SET password_hash = ? WHERE id = ?")) {
            ps.setString(1, hash);
            ps.setLong(2, userId);
            ps.executeUpdate();
        }
    }

    public void updateProfile(Connection c, User user) throws SQLException {
        String sql = "UPDATE users SET full_name = ?, email = ?, role_id = (SELECT id FROM roles WHERE code = ?), active = ? WHERE id = ?";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, user.getFullName());
            ps.setString(2, user.getEmail());
            ps.setString(3, user.getRole().name());
            ps.setBoolean(4, user.isActive());
            ps.setLong(5, user.getId());
            ps.executeUpdate();
        }
    }

    public void unlock(Connection c, long userId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "UPDATE users SET failed_attempts = 0, locked_until = NULL WHERE id = ?")) {
            ps.setLong(1, userId);
            ps.executeUpdate();
        }
    }

    private EnumSet<Permission> loadPermissions(Connection c, Role role) throws SQLException {
        EnumSet<Permission> set = EnumSet.noneOf(Permission.class);
        String sql = """
                SELECT p.code FROM role_permissions rp
                  JOIN permissions p ON p.id = rp.permission_id
                  JOIN roles r ON r.id = rp.role_id
                 WHERE r.code = ?
                """;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, role.name());
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    String code = rs.getString(1);
                    // Web portal permissions (WEB_...) are not desktop permissions and are skipped.
                    if (Permission.isKnown(code)) {
                        set.add(Permission.valueOf(code));
                    }
                }
            }
        }
        return set;
    }

    private User map(ResultSet rs) throws SQLException, ValidationException {
        Role role = Role.fromCode(rs.getString("role_code"));
        User user = UserFactory.create(role, rs.getString("username"), rs.getString("full_name"));
        user.setId(rs.getLong("id"));
        user.setEmail(rs.getString("email"));
        user.restorePasswordHash(rs.getString("password_hash"));
        user.setActive(rs.getBoolean("active"));
        user.setFailedAttempts(rs.getInt("failed_attempts"));
        user.setLockedUntil(toLocal(rs.getTimestamp("locked_until")));
        user.setLastLoginAt(toLocal(rs.getTimestamp("last_login_at")));
        user.setCreatedAt(toLocal(rs.getTimestamp("created_at")));
        return user;
    }

    static Timestamp toTimestamp(LocalDateTime t) {
        return t == null ? null : Timestamp.valueOf(t);
    }

    static LocalDateTime toLocal(Timestamp t) {
        return t == null ? null : t.toLocalDateTime();
    }
}
