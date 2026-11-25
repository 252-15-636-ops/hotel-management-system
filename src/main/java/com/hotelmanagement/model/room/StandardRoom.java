package com.hotelmanagement.model.room;

import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.value.Money;

public final class StandardRoom extends Room {

    public StandardRoom(String roomNumber, int floor, Money price) throws ValidationException {
        super(roomNumber, floor, price);
    }

    @Override
    public RoomCategory getCategory() {
        return RoomCategory.STANDARD;
    }

    @Override
    protected String defaultBedConfiguration() {
        return "Queen";
    }
}
