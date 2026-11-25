package com.hotelmanagement.model.billing;

import com.hotelmanagement.exception.PaymentFailedException;
import com.hotelmanagement.model.BaseEntity;
import com.hotelmanagement.model.contract.Payable;
import com.hotelmanagement.model.value.Money;

import java.time.LocalDateTime;

/**
 * Abstract payment (Phase 1, section 10). Shared rules (positive amount, timestamp,
 * the process template) live here. Each method supplies its own reference rule
 * through validateReference(), so the same process() call behaves differently per subclass.
 */
public abstract class Payment extends BaseEntity implements Payable {

    private final long invoiceId;
    private final Money amount;
    private final String reference;
    private final LocalDateTime paidAt;

    protected Payment(long invoiceId, Money amount, String reference, LocalDateTime paidAt)
            throws PaymentFailedException {
        if (invoiceId <= 0) {
            throw new PaymentFailedException("A payment must be linked to an invoice");
        }
        if (amount == null || !amount.isPositive()) {
            throw new PaymentFailedException("Payment amount must be greater than zero");
        }
        this.invoiceId = invoiceId;
        this.amount = amount;
        this.reference = validateReference(reference);
        this.paidAt = paidAt == null ? LocalDateTime.now() : paidAt;
    }

    /** The payment method this subclass implements. */
    public abstract PaymentMethod getMethod();

    /** Method-specific reference rule. Returns the normalised reference or throws. */
    protected abstract String validateReference(String reference) throws PaymentFailedException;

    /**
     * Template method: validates the payment before it is posted. Subclasses do not
     * override this; they only supply the reference rule above.
     */
    public final void process() throws PaymentFailedException {
        if (!amount.isPositive()) {
            throw new PaymentFailedException("Payment amount must be greater than zero");
        }
        if (getMethod() == null) {
            throw new PaymentFailedException("Payment method is required");
        }
    }

    public long getInvoiceId() {
        return invoiceId;
    }

    @Override
    public Money getAmount() {
        return amount;
    }

    public String getReference() {
        return reference;
    }

    public LocalDateTime getPaidAt() {
        return paidAt;
    }

    @Override
    public String describe() {
        return getMethod().getDisplayName() + " payment of " + amount.format()
                + (reference == null ? "" : " (ref " + reference + ")");
    }
}
