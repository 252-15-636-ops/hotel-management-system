package com.hotelmanagement.exception;

/** User input failed validation. The message names the field and the rule. */
public class ValidationException extends HotelException {
    private static final long serialVersionUID = 1L;

    public ValidationException(String message) {
        super(message);
    }
}
