package com.hotelmanagement.model.room;

import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.value.Money;

public final class ExecutiveRoom extends Room {

    public ExecutiveRoom(String roomNumber, int floor, Money price) throws ValidationException {
        super(roomNumber, floor, price);
    }

    @Override
    public RoomCategory getCategory() {
        return RoomCategory.EXECUTIVE;
    }

    @Override
    protected String defaultBedConfiguration() {
        return "King";
    }
}
