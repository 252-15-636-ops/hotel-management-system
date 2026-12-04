package com.hotelweb.security;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;

/**
 * Loads a staff user from the hotel database (the same users and roles the desktop app uses).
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
        return User.withUsername(row.username())
                .password(row.passwordHash())
                .authorities("ROLE_" + row.role())
                .accountLocked(locked)
                .disabled(!row.active())
                .build();
    }

    private record Row(String username, String passwordHash, boolean active, LocalDateTime lockedUntil, String role) {
    }
}
