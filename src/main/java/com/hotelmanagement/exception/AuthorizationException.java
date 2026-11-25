package com.hotelmanagement.exception;

/** The signed-in user lacks the permission required for an action. */
public class AuthorizationException extends HotelException {
    private static final long serialVersionUID = 1L;

    public AuthorizationException(String message) {
        super(message);
    }
}
