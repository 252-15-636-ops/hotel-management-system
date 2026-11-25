package com.hotelmanagement.model.room;

import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.value.Money;

public final class PresidentialSuite extends Room {

    public PresidentialSuite(String roomNumber, int floor, Money price) throws ValidationException {
        super(roomNumber, floor, price);
    }

    @Override
    public RoomCategory getCategory() {
        return RoomCategory.PRESIDENTIAL_SUITE;
    }

    @Override
    protected String defaultBedConfiguration() {
        return "King + living room";
    }
}
