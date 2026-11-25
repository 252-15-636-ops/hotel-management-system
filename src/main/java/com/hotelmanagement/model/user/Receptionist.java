package com.hotelmanagement.model.user;

import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.Role;

/** Front desk: guests, reservations, check-in, check-out, billing. */
public final class Receptionist extends User {

    public Receptionist(String username, String fullName) throws ValidationException {
        super(Role.RECEPTIONIST, username, fullName);
    }

    @Override
    public String dashboardTitle() {
        return "Front desk";
    }

    @Override
    public String describeDuties() {
        return "Registers guests, books rooms, checks guests in and out, takes payments.";
    }
}
