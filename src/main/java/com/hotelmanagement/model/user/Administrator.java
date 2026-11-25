package com.hotelmanagement.model.user;

import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.Role;

/** Full system access. Manages users, roles and hotel settings. */
public final class Administrator extends User {

    public Administrator(String username, String fullName) throws ValidationException {
        super(Role.ADMIN, username, fullName);
    }

    @Override
    public String dashboardTitle() {
        return "Administration overview";
    }

    @Override
    public String describeDuties() {
        return "Manages users, roles, hotel settings and has access to all modules.";
    }
}
