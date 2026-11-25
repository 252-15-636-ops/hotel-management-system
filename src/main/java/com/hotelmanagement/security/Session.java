package com.hotelmanagement.security;

import com.hotelmanagement.model.user.User;

import java.time.Duration;
import java.time.LocalDateTime;

/**
 * The signed-in user and their activity clock. Expires after the idle timeout
 * (default 30 minutes, FR-01). Every user action calls touch().
 */
public final class Session {

    private final User user;
    private final LocalDateTime startedAt;
    private LocalDateTime lastActivity;

    public Session(User user, LocalDateTime now) {
        this.user = user;
        this.startedAt = now;
        this.lastActivity = now;
    }

    public User getUser() {
        return user;
    }

    public LocalDateTime getStartedAt() {
        return startedAt;
    }

    public void touch(LocalDateTime now) {
        this.lastActivity = now;
    }

    public boolean isExpired(LocalDateTime now, int idleMinutes) {
        return Duration.between(lastActivity, now).toMinutes() >= idleMinutes;
    }
}
