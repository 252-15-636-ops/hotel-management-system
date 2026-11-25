package com.hotelmanagement.model.billing;

import com.hotelmanagement.exception.PaymentFailedException;
import com.hotelmanagement.model.value.Money;

import java.time.LocalDateTime;

/** Bank transfers must carry the bank's reference so the payment can be matched to a statement. */
public final class BankTransferPayment extends Payment {

    public BankTransferPayment(long invoiceId, Money amount, String bankReference, LocalDateTime paidAt)
            throws PaymentFailedException {
        super(invoiceId, amount, bankReference, paidAt);
    }

    @Override
    public PaymentMethod getMethod() {
        return PaymentMethod.BANK_TRANSFER;
    }

    @Override
    protected String validateReference(String reference) throws PaymentFailedException {
        if (reference == null || reference.trim().length() < 6) {
            throw new PaymentFailedException("Bank transfers need the bank reference (at least 6 characters)");
        }
        return reference.trim();
    }
}
