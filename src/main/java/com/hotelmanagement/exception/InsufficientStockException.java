package com.hotelmanagement.exception;

/** A stock-out would make quantity on hand negative. */
public class InsufficientStockException extends HotelException {
    private static final long serialVersionUID = 1L;

    public InsufficientStockException(String message) {
        super(message);
    }
}
