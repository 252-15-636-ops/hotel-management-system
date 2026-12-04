package com.hotelmanagement.model.user;

import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.Role;

/**
 * Creates the right User subclass for a role code read from the database.
 * Keeps the switch on Role in one place.
 */
public final class UserFactory {

    private UserFactory() {
    }

    public static User create(Role role, String username, String fullName) throws ValidationException {
        return switch (role) {
            case ADMIN -> new Administrator(username, fullName);
            case MANAGER -> new Manager(username, fullName);
            case RECEPTIONIST -> new Receptionist(username, fullName);
            case ACCOUNTANT -> new Accountant(username, fullName);
            case HOUSEKEEPING -> new HousekeepingStaff(username, fullName);
            case RESTAURANT -> new RestaurantStaff(username, fullName);
            case CUSTOMER -> new Customer(username, fullName);
        };
    }
}
