package com.hotelweb.security;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Loads a user from the hotel database (the same users, roles and permissions the desktop app uses).
 *
 * Authorities are:
 *  - ROLE_<roles.code>, used by the customer login and for the built-in role names;
 *  - one authority per web permission the role holds (permissions.code starting with WEB_), used for page access.
 * A locked account (locked_until in the future) and an inactive account are reported to Spring Security.
 */
@Service
public class DbUserDetailsService implements UserDetailsService {

    private final JdbcTemplate jdbc;

    public DbUserDetailsService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public UserDetails loadUserByUsername(String username) throws UsernameNotFoundException {
        var rows = jdbc.query("""
                SELECT u.username, u.password_hash, u.active, u.locked_until, r.code
                  FROM users u JOIN roles r ON r.id = u.role_id
                 WHERE u.username = ?
                """, (rs, n) -> new Row(
                    rs.getString("username"),
                    rs.getString("password_hash"),
                    rs.getBoolean("active"),
                    rs.getTimestamp("locked_until") == null ? null : rs.getTimestamp("locked_until").toLocalDateTime(),
                    rs.getString("code")), username);

        if (rows.isEmpty()) {
            throw new UsernameNotFoundException("Unknown user");
        }
        Row row = rows.get(0);
        boolean locked = row.lockedUntil() != null && row.lockedUntil().isAfter(LocalDateTime.now());

        List<String> authorities = new ArrayList<>();
        authorities.add("ROLE_" + row.role());
        authorities.addAll(webPermissions(row.role()));

        return User.withUsername(row.username())
                .password(row.passwordHash())
                .authorities(authorities.toArray(String[]::new))
                .accountLocked(locked)
                .disabled(!row.active())
                .build();
    }

    /** The WEB_ permissions a role holds. Desktop permissions are not used by the web portal. */
    private List<String> webPermissions(String roleCode) {
        return jdbc.queryForList("""
                SELECT p.code FROM role_permissions rp
                  JOIN permissions p ON p.id = rp.permission_id
                  JOIN roles r ON r.id = rp.role_id
                 WHERE r.code = ? AND LEFT(p.code, 4) = 'WEB_'
                 ORDER BY p.code
                """, String.class, roleCode);
    }

    private record Row(String username, String passwordHash, boolean active, LocalDateTime lockedUntil, String role) {
    }
}
