package com.hotelmanagement.model.user;

import com.hotelmanagement.model.BaseEntity;
import com.hotelmanagement.model.Permission;
import com.hotelmanagement.model.Role;
import com.hotelmanagement.model.contract.Authenticatable;
import com.hotelmanagement.exception.ValidationException;

import java.time.LocalDateTime;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/**
 * Abstract staff user. Each role has its own subclass (inheritance, Phase 1 section 10).
 *
 * Shared behaviour (login state, lockout, permissions) lives here.
 * Role-specific behaviour (dashboard title, duties) is overridden in subclasses,
 * so callers use the User reference and the correct version runs (polymorphism).
 */
public abstract class User extends BaseEntity implements Authenticatable {

    private final Role role;
    private String username;
    private String passwordHash;
    private String fullName;
    private String email;
    private boolean active = true;
    private int failedAttempts;
    private LocalDateTime lockedUntil;
    private LocalDateTime lastLoginAt;
    private Set<Permission> permissions = EnumSet.noneOf(Permission.class);

    protected User(Role role, String username, String fullName) throws ValidationException {
        this.role = role;
        setUsername(username);
        setFullName(fullName);
    }

    // ---- Encapsulated state -------------------------------------------------

    public Role getRole() {
        return role;
    }

    @Override
    public String getUsername() {
        return username;
    }

    public void setUsername(String username) throws ValidationException {
        if (username == null || !username.matches("[A-Za-z0-9._-]{3,50}")) {
            throw new ValidationException("Username must be 3 to 50 letters, digits, dot, dash or underscore");
        }
        this.username = username;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    /** Stores a BCrypt hash. Plain text is never accepted here. */
    public void setPasswordHash(String passwordHash) {
        if (passwordHash == null || !passwordHash.startsWith("$2")) {
            throw new IllegalArgumentException("Password must be stored as a BCrypt hash");
        }
        this.passwordHash = passwordHash;
    }

    /**
     * Used only when loading a row. Accepts the placeholder that the sample data uses until the
     * demo seeder runs, so loading a user never fails. Login still rejects placeholders.
     */
    public void restorePasswordHash(String storedHash) {
        this.passwordHash = storedHash;
    }

    public String getFullName() {
        return fullName;
    }

    public void setFullName(String fullName) throws ValidationException {
        if (fullName == null || fullName.isBlank() || fullName.length() > 120) {
            throw new ValidationException("Full name is required (max 120 characters)");
        }
        this.fullName = fullName.trim();
    }

    public String getEmail() {
        return email;
    }

    public void setEmail(String email) {
        this.email = (email == null || email.isBlank()) ? null : email.trim();
    }

    @Override
    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    public int getFailedAttempts() {
        return failedAttempts;
    }

    public void setFailedAttempts(int failedAttempts) {
        this.failedAttempts = failedAttempts;
    }

    public LocalDateTime getLockedUntil() {
        return lockedUntil;
    }

    public void setLockedUntil(LocalDateTime lockedUntil) {
        this.lockedUntil = lockedUntil;
    }

    public LocalDateTime getLastLoginAt() {
        return lastLoginAt;
    }

    public void setLastLoginAt(LocalDateTime lastLoginAt) {
        this.lastLoginAt = lastLoginAt;
    }

    public Set<Permission> getPermissions() {
        return Collections.unmodifiableSet(permissions);
    }

    public void setPermissions(Set<Permission> permissions) {
        this.permissions = EnumSet.copyOf(permissions.isEmpty()
                ? EnumSet.noneOf(Permission.class) : permissions);
    }

    public boolean hasPermission(Permission permission) {
        return permissions.contains(permission);
    }

    // ---- Shared domain behaviour -------------------------------------------

    @Override
    public boolean isLocked(LocalDateTime now) {
        return lockedUntil != null && lockedUntil.isAfter(now);
    }

    /** Records a failed login. Locks the account when the limit is reached. */
    public void recordFailedAttempt(int maxAttempts, int lockMinutes, LocalDateTime now) {
        failedAttempts++;
        if (failedAttempts >= maxAttempts) {
            lockedUntil = now.plusMinutes(lockMinutes);
            failedAttempts = 0;
        }
    }

    public void recordSuccessfulLogin(LocalDateTime now) {
        failedAttempts = 0;
        lockedUntil = null;
        lastLoginAt = now;
    }

    // ---- Polymorphic behaviour (overridden per role) -----------------------

    /** Title shown on the dashboard header for this role. */
    public abstract String dashboardTitle();

    /** One-line description of the job, shown on the profile screen. */
    public abstract String describeDuties();

    @Override
    public String toString() {
        return fullName + " (" + role.getDisplayName() + ")";
    }
}
