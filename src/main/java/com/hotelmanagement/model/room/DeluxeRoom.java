package com.hotelmanagement.model.room;

import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.value.Money;

public final class DeluxeRoom extends Room {

    public DeluxeRoom(String roomNumber, int floor, Money price) throws ValidationException {
        super(roomNumber, floor, price);
    }

    @Override
    public RoomCategory getCategory() {
        return RoomCategory.DELUXE;
    }

    @Override
    protected String defaultBedConfiguration() {
        return "Queen";
    }
}
