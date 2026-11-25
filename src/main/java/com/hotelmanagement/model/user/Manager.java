package com.hotelmanagement.model.user;

import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.Role;

/** Operational oversight: occupancy, staff, revenue and reports. Finance is read-only. */
public final class Manager extends User {

    public Manager(String username, String fullName) throws ValidationException {
        super(Role.MANAGER, username, fullName);
    }

    @Override
    public String dashboardTitle() {
        return "Operations dashboard";
    }

    @Override
    public String describeDuties() {
        return "Monitors occupancy and revenue, manages staff, reviews reports.";
    }
}
