package com.hotelmanagement.service;

import com.hotelmanagement.exception.AuthenticationException;
import com.hotelmanagement.exception.HotelException;
import com.hotelmanagement.model.user.User;
import com.hotelmanagement.repository.Database;
import com.hotelmanagement.repository.SystemRepository;
import com.hotelmanagement.repository.UserRepository;
import com.hotelmanagement.security.PasswordHasher;
import com.hotelmanagement.security.Session;
import com.hotelmanagement.security.SessionContext;

import java.time.LocalDateTime;
import java.util.Map;

/**
 * Sign-in with lockout (FR-01). The failed-attempt count is committed even when the login
 * is refused, so the lockout survives the exception. That is why the decision is made inside
 * the transaction and the exception is thrown after it commits.
 */
public final class AuthService {

    private final UserRepository users = new UserRepository();
    private final SystemRepository system = new SystemRepository();
    private final PasswordHasher hasher;

    public AuthService(PasswordHasher hasher) {
        this.hasher = hasher;
    }

    private record Outcome(User user, String refusal) {
    }

    public Session login(String username, String password) throws HotelException {
        if (username == null || username.isBlank() || password == null || password.isEmpty()) {
            throw new AuthenticationException("Enter your username and password");
        }
        String name = username.trim();

        Outcome outcome = Database.transact(c -> {
            Map<String, String> settings = system.settings(c);
            int maxAttempts = Integer.parseInt(settings.getOrDefault("auth.max_failed_logins", "5"));
            int lockMinutes = Integer.parseInt(settings.getOrDefault("auth.lock_minutes", "15"));
            LocalDateTime now = LocalDateTime.now();

            var found = users.findByUsername(c, name);
            if (found.isEmpty()) {
                system.audit(c, null, name, "LOGIN_FAILED", "USER", null, "Unknown username");
                return new Outcome(null, "Invalid username or password");
            }
            User user = found.get();
            if (!user.isActive()) {
                system.audit(c, user.getId(), user.getUsername(), "LOGIN_REFUSED", "USER", user.getId(), "Inactive account");
                return new Outcome(null, "This account is inactive. Ask the administrator.");
            }
            if (user.isLocked(now)) {
                system.audit(c, user.getId(), user.getUsername(), "LOGIN_REFUSED", "USER", user.getId(), "Locked");
                return new Outcome(null, "Account is locked until " + user.getLockedUntil().toLocalTime().withNano(0)
                        + ". Ask the administrator to unlock it.");
            }
            if (!hasher.matches(password, user.getPasswordHash())) {
                user.recordFailedAttempt(maxAttempts, lockMinutes, now);
                users.updateLoginState(c, user);
                system.audit(c, user.getId(), user.getUsername(), "LOGIN_FAILED", "USER", user.getId(),
                        "Wrong password, failed attempts " + user.getFailedAttempts());
                return new Outcome(null, "Invalid username or password");
            }
            user.recordSuccessfulLogin(now);
            users.updateLoginState(c, user);
            system.audit(c, user.getId(), user.getUsername(), "LOGIN_SUCCESS", "USER", user.getId(), "Signed in");
            return new Outcome(user, null);
        });

        if (outcome.refusal() != null) {
            throw new AuthenticationException(outcome.refusal());
        }
        Session session = new Session(outcome.user(), LocalDateTime.now());
        SessionContext.start(session);
        return session;
    }

    /** Ends the session and writes the audit entry. */
    public void logout() {
        SessionContext.current().ifPresent(s -> {
            try {
                Database.transact(c -> {
                    system.audit(c, s.getUser().getId(), s.getUser().getUsername(), "LOGOUT", "USER",
                            s.getUser().getId(), "Signed out");
                    return null;
                });
            } catch (HotelException ignored) {
                // Logging out must succeed even if the database is unreachable.
            }
        });
        SessionContext.end();
    }

    /** True when the idle timeout has passed. The UI calls logout() and returns to the login screen. */
    public boolean isSessionExpired(int idleMinutes) {
        return SessionContext.current()
                .map(s -> s.isExpired(LocalDateTime.now(), idleMinutes))
                .orElse(true);
    }

    public void touch() {
        SessionContext.current().ifPresent(s -> s.touch(LocalDateTime.now()));
    }
}
