package com.hotelmanagement.exception;

/**
 * Base type for all domain and infrastructure errors in the application.
 * Catching HotelException lets a controller show one friendly message for any
 * known failure, while subclasses still carry the specific category.
 */
public abstract class HotelException extends Exception {

    private static final long serialVersionUID = 1L;

    protected HotelException(String message) {
        super(message);
    }

    protected HotelException(String message, Throwable cause) {
        super(message, cause);
    }

    /** Text that is safe to show to a user (no SQL, no stack trace). */
    public String userMessage() {
        return getMessage();
    }
}
