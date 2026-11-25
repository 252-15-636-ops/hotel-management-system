package com.hotelmanagement.exception;

/** A room status change is not in the allowed transition table (Phase 1, section 8.3). */
public class InvalidRoomStatusTransitionException extends HotelException {
    private static final long serialVersionUID = 1L;

    public InvalidRoomStatusTransitionException(String message) {
        super(message);
    }
}
