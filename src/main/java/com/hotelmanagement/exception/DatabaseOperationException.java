package com.hotelmanagement.exception;

/**
 * Wraps any failure from the database layer (SQLException, pool exhaustion,
 * missing configuration). Repositories throw this so services and controllers
 * never depend on JDBC types (ADR-0003).
 */
public class DatabaseOperationException extends HotelException {

    private static final long serialVersionUID = 1L;

    public DatabaseOperationException(String message) {
        super(message);
    }

    public DatabaseOperationException(String message, Throwable cause) {
        super(message, cause);
    }
}
