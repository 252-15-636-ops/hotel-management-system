package com.hotelmanagement.model.user;

import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.Role;

/** A guest who registered on the website. Can search and book rooms online; no staff permissions. */
public final class Customer extends User {

    public Customer(String username, String fullName) throws ValidationException {
        super(Role.CUSTOMER, username, fullName);
    }

    @Override
    public String dashboardTitle() {
        return "My bookings";
    }

    @Override
    public String describeDuties() {
        return "Searches rooms, books stays and pays for them online.";
    }
}
