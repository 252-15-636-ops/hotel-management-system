package com.hotelmanagement.exception;

/** Login failed: bad credentials, inactive or locked account, or expired session. */
public class AuthenticationException extends HotelException {
    private static final long serialVersionUID = 1L;

    public AuthenticationException(String message) {
        super(message);
    }
}
