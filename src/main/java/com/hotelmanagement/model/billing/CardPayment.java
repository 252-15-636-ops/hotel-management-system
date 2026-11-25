package com.hotelmanagement.model.billing;

import com.hotelmanagement.exception.PaymentFailedException;
import com.hotelmanagement.model.value.Money;

import java.time.LocalDateTime;

/**
 * Card payments store only the transaction reference and the last four digits
 * of the card. Full card numbers are never accepted (PCI-style minimum).
 */
public final class CardPayment extends Payment {

    public CardPayment(long invoiceId, Money amount, String reference, LocalDateTime paidAt)
            throws PaymentFailedException {
        super(invoiceId, amount, reference, paidAt);
    }

    @Override
    public PaymentMethod getMethod() {
        return PaymentMethod.CARD;
    }

    @Override
    protected String validateReference(String reference) throws PaymentFailedException {
        if (reference == null || reference.isBlank()) {
            throw new PaymentFailedException("Card payments need a transaction reference or last four digits");
        }
        String ref = reference.trim();
        if (ref.matches("\\d{13,19}")) {
            throw new PaymentFailedException("Full card numbers must not be stored. Enter the last four digits only.");
        }
        return ref;
    }
}
