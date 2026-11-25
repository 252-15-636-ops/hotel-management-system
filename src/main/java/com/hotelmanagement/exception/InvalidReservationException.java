package com.hotelmanagement.exception;

/** A reservation request or action is not allowed: bad dates, no rooms, wrong state. */
public class InvalidReservationException extends HotelException {
    private static final long serialVersionUID = 1L;

    public InvalidReservationException(String message) {
        super(message);
    }
}
