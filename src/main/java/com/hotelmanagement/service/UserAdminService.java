package com.hotelmanagement.service;

import com.hotelmanagement.exception.HotelException;
import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.Permission;
import com.hotelmanagement.model.Role;
import com.hotelmanagement.model.user.User;
import com.hotelmanagement.model.user.UserFactory;
import com.hotelmanagement.repository.Database;
import com.hotelmanagement.repository.UserRepository;
import com.hotelmanagement.security.AuthorizationService;
import com.hotelmanagement.security.PasswordHasher;
import com.hotelmanagement.security.SessionContext;

import java.util.List;

/** Administrator tools: users, roles, unlocking accounts and resetting passwords (FR-01). */
public final class UserAdminService {

    private final UserRepository users = new UserRepository();
    private final PasswordHasher hasher;
    private final AuthorizationService auth;
    private final AuditService audit;

    public UserAdminService(PasswordHasher hasher, AuthorizationService auth, AuditService audit) {
        this.hasher = hasher;
        this.auth = auth;
        this.audit = audit;
    }

    public List<User> list() throws HotelException {
        auth.require(Permission.USER_MANAGE);
        return Database.read(users::findAll);
    }

    public long create(String username, String fullName, String email, Role role, String initialPassword)
            throws HotelException {
        auth.require(Permission.USER_MANAGE);
        User user = UserFactory.create(role, username, fullName);
        user.setEmail(email);
        user.setPasswordHash(hasher.hash(initialPassword));
        return Database.transact(c -> {
            if (users.findByUsername(c, username).isPresent()) {
                throw new ValidationException("Username " + username + " is already taken");
            }
            long id = users.insert(c, user);
            audit.record(c, "USER_CREATED", "USER", id, username + " as " + role);
            return id;
        });
    }

    public void updateProfile(User user, String fullName, String email, Role role, boolean active)
            throws HotelException {
        auth.require(Permission.USER_MANAGE);
        long me = SessionContext.require().getUser().getId();
        if (user.getId() == me && !active) {
            throw new ValidationException("You cannot deactivate your own account");
        }
        Database.transact(c -> {
            User current = users.findByUsername(c, user.getUsername()).orElseThrow();
            current.setFullName(fullName);
            current.setEmail(email);
            // Role change: rebuild the subclass so permissions follow the new role.
            User replacement = UserFactory.create(role, current.getUsername(), current.getFullName());
            replacement.setId(current.getId());
            replacement.setEmail(current.getEmail());
            replacement.setPasswordHash(current.getPasswordHash());
            replacement.setActive(active);
            users.updateProfile(c, replacement);
            audit.record(c, "USER_UPDATED", "USER", current.getId(), current.getUsername() + " " + role + " active=" + active);
            return null;
        });
    }

    public void resetPassword(User user, String newPassword) throws HotelException {
        auth.require(Permission.USER_MANAGE);
        String hash = hasher.hash(newPassword);
        Database.transact(c -> {
            users.updatePasswordHash(c, user.getId(), hash);
            audit.record(c, "PASSWORD_RESET", "USER", user.getId(), user.getUsername());
            return null;
        });
    }

    public void unlock(User user) throws HotelException {
        auth.require(Permission.USER_MANAGE);
        Database.transact(c -> {
            users.unlock(c, user.getId());
            audit.record(c, "USER_UNLOCKED", "USER", user.getId(), user.getUsername());
            return null;
        });
    }
}
