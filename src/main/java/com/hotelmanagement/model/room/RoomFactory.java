package com.hotelmanagement.model.room;

import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.value.Money;

/** Builds the correct Room subclass for a category code read from the database. */
public final class RoomFactory {

    private RoomFactory() {
    }

    public static Room create(RoomCategory category, String roomNumber, int floor, Money price)
            throws ValidationException {
        return switch (category) {
            case STANDARD -> new StandardRoom(roomNumber, floor, price);
            case DELUXE -> new DeluxeRoom(roomNumber, floor, price);
            case SUPER_DELUXE -> new SuperDeluxeRoom(roomNumber, floor, price);
            case EXECUTIVE -> new ExecutiveRoom(roomNumber, floor, price);
            case SUITE -> new SuiteRoom(roomNumber, floor, price);
            case PRESIDENTIAL_SUITE -> new PresidentialSuite(roomNumber, floor, price);
        };
    }
}
