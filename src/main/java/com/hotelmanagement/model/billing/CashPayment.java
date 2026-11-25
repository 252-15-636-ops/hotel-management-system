package com.hotelmanagement.model.billing;

import com.hotelmanagement.exception.PaymentFailedException;
import com.hotelmanagement.model.value.Money;

import java.time.LocalDateTime;

/** Cash needs no reference. A receipt number is optional. */
public final class CashPayment extends Payment {

    public CashPayment(long invoiceId, Money amount, String receiptNumber, LocalDateTime paidAt)
            throws PaymentFailedException {
        super(invoiceId, amount, receiptNumber, paidAt);
    }

    @Override
    public PaymentMethod getMethod() {
        return PaymentMethod.CASH;
    }

    @Override
    protected String validateReference(String reference) {
        return reference == null || reference.isBlank() ? null : reference.trim();
    }
}
