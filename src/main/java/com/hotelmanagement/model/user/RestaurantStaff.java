package com.hotelmanagement.model.user;

import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.Role;

/** Restaurant: menu, orders, and charges posted to guest bills. */
public final class RestaurantStaff extends User {

    public RestaurantStaff(String username, String fullName) throws ValidationException {
        super(Role.RESTAURANT, username, fullName);
    }

    @Override
    public String dashboardTitle() {
        return "Restaurant orders";
    }

    @Override
    public String describeDuties() {
        return "Manages the menu and orders, and posts room-service charges to guest bills.";
    }
}
