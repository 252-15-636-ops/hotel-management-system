package com.hotelmanagement.service;

import com.hotelmanagement.exception.HotelException;
import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.Permission;
import com.hotelmanagement.model.Role;
import com.hotelmanagement.repository.Database;
import com.hotelmanagement.repository.RoleRepository;
import com.hotelmanagement.security.AuthorizationService;

import java.util.EnumSet;
import java.util.Set;

/**
 * Lets an administrator change which permissions each role holds (FR-01: manage permissions).
 * The administrator's own user-management permission cannot be removed, so the system always
 * keeps one way back in.
 */
public final class RoleAdminService {

    private final RoleRepository roles = new RoleRepository();
    private final AuthorizationService auth;
    private final AuditService audit;

    public RoleAdminService(AuthorizationService auth, AuditService audit) {
        this.auth = auth;
        this.audit = audit;
    }

    public Set<Permission> granted(Role role) throws HotelException {
        auth.require(Permission.USER_MANAGE);
        return Database.read(c -> roles.grantedPermissions(c, role.name()));
    }

    public void save(Role role, Set<Permission> permissions) throws HotelException {
        auth.require(Permission.USER_MANAGE);
        Set<Permission> chosen = EnumSet.noneOf(Permission.class);
        chosen.addAll(permissions);
        if (role == Role.ADMIN && !chosen.contains(Permission.USER_MANAGE)) {
            throw new ValidationException("The administrator role must keep user management");
        }
        Database.transact(c -> {
            roles.replacePermissions(c, role.name(), chosen);
            audit.record(c, "ROLE_PERMISSIONS_CHANGED", "ROLE", null, role + " now has " + chosen.size() + " permissions");
            return null;
        });
    }
}
