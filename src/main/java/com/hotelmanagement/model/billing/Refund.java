package com.hotelmanagement.model.billing;

import com.hotelmanagement.exception.PaymentFailedException;
import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.BaseEntity;
import com.hotelmanagement.model.value.Money;

import java.time.LocalDateTime;

/** A refund against one payment. A reason is mandatory (Phase 1, FR-07). */
public final class Refund extends BaseEntity {

    private final long paymentId;
    private final long invoiceId;
    private final Money amount;
    private final String reason;
    private final LocalDateTime refundedAt;

    public Refund(long paymentId, long invoiceId, Money amount, String reason) throws PaymentFailedException,
            ValidationException {
        if (amount == null || !amount.isPositive()) {
            throw new PaymentFailedException("Refund amount must be greater than zero");
        }
        if (reason == null || reason.isBlank()) {
            throw new ValidationException("A reason is required for a refund");
        }
        this.paymentId = paymentId;
        this.invoiceId = invoiceId;
        this.amount = amount;
        this.reason = reason.trim();
        this.refundedAt = LocalDateTime.now();
    }

    public long getPaymentId() {
        return paymentId;
    }

    public long getInvoiceId() {
        return invoiceId;
    }

    public Money getAmount() {
        return amount;
    }

    public String getReason() {
        return reason;
    }

    public LocalDateTime getRefundedAt() {
        return refundedAt;
    }
}
