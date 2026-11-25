package com.hotelmanagement.model.user;

import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.Role;

/** Housekeeping: assigned rooms, cleaning status, maintenance reports. */
public final class HousekeepingStaff extends User {

    public HousekeepingStaff(String username, String fullName) throws ValidationException {
        super(Role.HOUSEKEEPING, username, fullName);
    }

    @Override
    public String dashboardTitle() {
        return "My rooms";
    }

    @Override
    public String describeDuties() {
        return "Cleans assigned rooms, updates their status and reports maintenance problems.";
    }
}
