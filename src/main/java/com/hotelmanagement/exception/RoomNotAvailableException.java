package com.hotelmanagement.exception;

/** A requested room is already held for one or more nights in the requested range. */
public class RoomNotAvailableException extends HotelException {
    private static final long serialVersionUID = 1L;

    public RoomNotAvailableException(String message) {
        super(message);
    }

    public RoomNotAvailableException(String message, Throwable cause) {
        super(message, cause);
    }
}
