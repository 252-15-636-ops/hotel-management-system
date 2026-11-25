package com.hotelmanagement.security;

import com.hotelmanagement.exception.AuthorizationException;
import com.hotelmanagement.model.Permission;

/**
 * Permission checks used by services. The UI hides controls for convenience, but
 * every service method calls require(...) first, so the rule holds even if a screen is wrong.
 */
public final class AuthorizationService {

    public void require(Permission permission) throws AuthorizationException {
        Session session = SessionContext.current()
                .orElseThrow(() -> new AuthorizationException("Please sign in first"));
        if (!session.getUser().hasPermission(permission)) {
            throw new AuthorizationException("Your role does not allow this action (" + permission.name() + ")");
        }
    }

    public boolean can(Permission permission) {
        return SessionContext.current()
                .map(s -> s.getUser().hasPermission(permission))
                .orElse(false);
    }
}
