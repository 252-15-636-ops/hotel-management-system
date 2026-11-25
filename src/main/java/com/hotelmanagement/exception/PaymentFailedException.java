package com.hotelmanagement.exception;

/** A payment or refund was rejected: invalid amount, exceeds balance, or missing reference. */
public class PaymentFailedException extends HotelException {
    private static final long serialVersionUID = 1L;

    public PaymentFailedException(String message) {
        super(message);
    }
}
