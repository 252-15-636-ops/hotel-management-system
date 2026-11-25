package com.hotelmanagement.model.room;

import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.value.Money;

public final class SuiteRoom extends Room {

    public SuiteRoom(String roomNumber, int floor, Money price) throws ValidationException {
        super(roomNumber, floor, price);
    }

    @Override
    public RoomCategory getCategory() {
        return RoomCategory.SUITE;
    }

    @Override
    protected String defaultBedConfiguration() {
        return "King + sofa bed";
    }
}
