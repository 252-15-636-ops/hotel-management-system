package com.hotelmanagement.model.billing;

import com.hotelmanagement.exception.PaymentFailedException;
import com.hotelmanagement.model.BaseEntity;
import com.hotelmanagement.model.value.Money;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Invoice aggregate. Totals are calculated here from the items, the discount and the tax rate.
 * Paid and balance are kept in step with the payments (ADR-0005), and a payment
 * can never push the balance below zero.
 */
public class Invoice extends BaseEntity {

    private String invoiceNumber;
    private Long reservationId;
    private Long guestId;
    private final List<InvoiceItem> items = new ArrayList<>();
    private Money discount = Money.ZERO;
    private BigDecimal taxRate = BigDecimal.ZERO;   // percent, e.g. 10.00
    private Money paid = Money.ZERO;
    private InvoiceStatus status = InvoiceStatus.OPEN;

    public Invoice(String invoiceNumber, Long reservationId, Long guestId, BigDecimal taxRate) {
        this.invoiceNumber = invoiceNumber;
        this.reservationId = reservationId;
        this.guestId = guestId;
        setTaxRate(taxRate);
    }

    public String getInvoiceNumber() {
        return invoiceNumber;
    }

    public Long getReservationId() {
        return reservationId;
    }

    public Long getGuestId() {
        return guestId;
    }

    public InvoiceStatus getStatus() {
        return status;
    }

    public void setStatus(InvoiceStatus status) {
        this.status = status;
    }

    public List<InvoiceItem> getItems() {
        return Collections.unmodifiableList(items);
    }

    public void addItem(InvoiceItem item) {
        if (status == InvoiceStatus.PAID || status == InvoiceStatus.VOID) {
            throw new IllegalStateException("Cannot add charges to a " + status + " invoice");
        }
        items.add(item);
    }

    public Money getDiscount() {
        return discount;
    }

    public void setDiscount(Money discount) {
        if (discount == null || discount.isNegative()) {
            throw new IllegalArgumentException("Discount must be zero or more");
        }
        this.discount = discount;
    }

    public BigDecimal getTaxRate() {
        return taxRate;
    }

    public void setTaxRate(BigDecimal taxRate) {
        if (taxRate == null || taxRate.signum() < 0 || taxRate.compareTo(BigDecimal.valueOf(100)) > 0) {
            throw new IllegalArgumentException("Tax rate must be between 0 and 100 percent");
        }
        this.taxRate = taxRate;
    }

    public Money subtotal() {
        Money sum = Money.ZERO;
        for (InvoiceItem item : items) {
            sum = sum.add(item.lineTotal());
        }
        return sum;
    }

    public Money taxAmount() {
        Money taxable = subtotal().subtract(discount);
        if (taxable.isNegative()) {
            return Money.ZERO;
        }
        return taxable.percent(taxRate);
    }

    /** subtotal - discount + tax. The discount cannot exceed the subtotal. */
    public Money total() {
        Money afterDiscount = subtotal().subtract(discount);
        if (afterDiscount.isNegative()) {
            afterDiscount = Money.ZERO;
        }
        return afterDiscount.add(taxAmount());
    }

    public Money paidAmount() {
        return paid;
    }

    public void setPaidAmount(Money paid) {
        this.paid = paid;
    }

    public Money balanceDue() {
        Money balance = total().subtract(paid);
        return balance.isNegative() ? Money.ZERO : balance;
    }

    /** Applies a payment. Rejects amounts above the outstanding balance. */
    public void applyPayment(Money amount) throws PaymentFailedException {
        if (status == InvoiceStatus.VOID) {
            throw new PaymentFailedException("Invoice " + invoiceNumber + " is void");
        }
        if (amount == null || !amount.isPositive()) {
            throw new PaymentFailedException("Payment amount must be greater than zero");
        }
        if (amount.compareTo(balanceDue()) > 0) {
            throw new PaymentFailedException("Amount " + amount.format()
                    + " is more than the balance due " + balanceDue().format());
        }
        paid = paid.add(amount);
        refreshStatus();
    }

    /** Reduces the paid amount when a refund is processed. */
    public void applyRefund(Money amount) throws PaymentFailedException {
        if (amount == null || !amount.isPositive()) {
            throw new PaymentFailedException("Refund amount must be greater than zero");
        }
        if (amount.compareTo(paid) > 0) {
            throw new PaymentFailedException("Refund is more than the amount paid (" + paid.format() + ")");
        }
        paid = paid.subtract(amount);
        refreshStatus();
    }

    private void refreshStatus() {
        if (status == InvoiceStatus.VOID) {
            return;
        }
        if (balanceDue().isZero() && total().isPositive()) {
            status = InvoiceStatus.PAID;
        } else if (paid.isPositive()) {
            status = InvoiceStatus.PARTIALLY_PAID;
        } else {
            status = InvoiceStatus.OPEN;
        }
    }

    /** Used by repositories when the invoice number is assigned after the first save. */
    public void setInvoiceNumber(String invoiceNumber) {
        this.invoiceNumber = invoiceNumber;
    }
}
