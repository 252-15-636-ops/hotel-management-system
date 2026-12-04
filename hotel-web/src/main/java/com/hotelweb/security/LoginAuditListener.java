package com.hotelweb.security;

import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.event.AuthenticationFailureBadCredentialsEvent;
import org.springframework.security.authentication.event.AuthenticationSuccessEvent;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * Lockout and audit for sign-ins, as in the desktop app:
 * 5 wrong passwords lock the account for 15 minutes; a successful sign-in clears the count.
 * Every sign-in attempt is written to the audit_logs table.
 */
@Component
public class LoginAuditListener {

    static final int MAX_FAILED_ATTEMPTS = 5;
    static final int LOCK_MINUTES = 15;

    private final JdbcTemplate jdbc;

    public LoginAuditListener(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @EventListener
    public void onBadCredentials(AuthenticationFailureBadCredentialsEvent event) {
        String username = event.getAuthentication().getName();
        Long userId = userId(username);
        if (userId == null) {
            audit(null, username, "LOGIN_FAILED", "Unknown username on the web login");
            return;
        }
        int attempts = jdbc.queryForObject("SELECT failed_attempts FROM users WHERE id = ?", Integer.class, userId) + 1;
        if (attempts >= MAX_FAILED_ATTEMPTS) {
            jdbc.update("UPDATE users SET failed_attempts = 0, locked_until = ? WHERE id = ?",
                    LocalDateTime.now().plusMinutes(LOCK_MINUTES), userId);
        } else {
            jdbc.update("UPDATE users SET failed_attempts = ? WHERE id = ?", attempts, userId);
        }
        audit(userId, username, "LOGIN_FAILED", "Wrong password on the web login (attempt " + attempts + ")");
    }

    @EventListener
    public void onSuccess(AuthenticationSuccessEvent event) {
        String username = event.getAuthentication().getName();
        Long userId = userId(username);
        if (userId == null) {
            return;
        }
        jdbc.update("UPDATE users SET failed_attempts = 0, locked_until = NULL, last_login_at = ? WHERE id = ?",
                LocalDateTime.now(), userId);
        audit(userId, username, "LOGIN_SUCCESS", "Signed in on the web");
    }

    private Long userId(String username) {
        var ids = jdbc.queryForList("SELECT id FROM users WHERE username = ?", Long.class, username);
        return ids.isEmpty() ? null : ids.get(0);
    }

    private void audit(Long userId, String username, String action, String detail) {
        jdbc.update("INSERT INTO audit_logs (user_id, username_snapshot, action, entity_type, entity_id, detail) VALUES (?, ?, ?, 'USER', ?, ?)",
                userId, username, action, userId, detail);
    }
}
