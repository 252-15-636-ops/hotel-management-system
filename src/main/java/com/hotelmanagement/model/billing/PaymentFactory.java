package com.hotelmanagement.model.billing;

import com.hotelmanagement.exception.PaymentFailedException;
import com.hotelmanagement.model.value.Money;

import java.time.LocalDateTime;

/** Creates the right Payment subclass from the method chosen on screen. */
public final class PaymentFactory {

    private PaymentFactory() {
    }

    public static Payment create(PaymentMethod method, long invoiceId, Money amount, String reference)
            throws PaymentFailedException {
        if (method == null) {
            throw new PaymentFailedException("Choose a payment method");
        }
        LocalDateTime now = LocalDateTime.now();
        return switch (method) {
            case CASH -> new CashPayment(invoiceId, amount, reference, now);
            case CARD -> new CardPayment(invoiceId, amount, reference, now);
            case BANK_TRANSFER -> new BankTransferPayment(invoiceId, amount, reference, now);
            case MOBILE_FINANCIAL -> new MobilePayment(invoiceId, amount, reference, now);
        };
    }
}
