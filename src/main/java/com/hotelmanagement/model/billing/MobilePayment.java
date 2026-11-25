package com.hotelmanagement.model.billing;

import com.hotelmanagement.exception.PaymentFailedException;
import com.hotelmanagement.model.value.Money;

import java.time.LocalDateTime;

/** Mobile financial services need the provider's transaction ID. */
public final class MobilePayment extends Payment {

    public MobilePayment(long invoiceId, Money amount, String transactionId, LocalDateTime paidAt)
            throws PaymentFailedException {
        super(invoiceId, amount, transactionId, paidAt);
    }

    @Override
    public PaymentMethod getMethod() {
        return PaymentMethod.MOBILE_FINANCIAL;
    }

    @Override
    protected String validateReference(String reference) throws PaymentFailedException {
        if (reference == null || !reference.trim().matches("[A-Za-z0-9-]{6,30}")) {
            throw new PaymentFailedException(
                    "Mobile payments need the provider transaction ID (6 to 30 letters, digits or dashes)");
        }
        return reference.trim();
    }
}
