package com.hotelmanagement.service;

import com.hotelmanagement.exception.HotelException;
import com.hotelmanagement.exception.PaymentFailedException;
import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.Permission;
import com.hotelmanagement.model.billing.Invoice;
import com.hotelmanagement.model.billing.InvoiceItem;
import com.hotelmanagement.model.billing.InvoiceStatus;
import com.hotelmanagement.model.billing.Payment;
import com.hotelmanagement.model.billing.PaymentFactory;
import com.hotelmanagement.model.billing.PaymentMethod;
import com.hotelmanagement.model.billing.Refund;
import com.hotelmanagement.model.value.Money;
import com.hotelmanagement.repository.BillingRepository;
import com.hotelmanagement.repository.BillingRepository.InvoiceSummary;
import com.hotelmanagement.repository.BillingRepository.PaymentRow;
import com.hotelmanagement.repository.Database;
import com.hotelmanagement.security.AuthorizationService;
import com.hotelmanagement.security.SessionContext;

import java.math.BigDecimal;
import java.util.List;

/** Invoices, payments and refunds (FR-07). Money rules are enforced by the model; storage is in one transaction. */
public final class BillingService {

    /** Invoice plus its payment history and the payments that can still be refunded. */
    public record InvoiceDetail(Invoice invoice, List<PaymentRow> payments, List<PaymentRow> refundable) {
    }

    private final BillingRepository billing = new BillingRepository();
    private final AuthorizationService auth;
    private final AuditService audit;

    public BillingService(AuthorizationService auth, AuditService audit) {
        this.auth = auth;
        this.audit = audit;
    }

    public List<InvoiceSummary> list(InvoiceStatus status, String text) throws HotelException {
        auth.require(Permission.INVOICE_VIEW);
        return Database.read(c -> billing.list(c, status, text));
    }

    public InvoiceDetail detail(long invoiceId) throws HotelException {
        auth.require(Permission.INVOICE_VIEW);
        return Database.read(c -> {
            Invoice inv = billing.findById(c, invoiceId)
                    .orElseThrow(() -> new ValidationException("Invoice not found"));
            return new InvoiceDetail(inv, billing.paymentsFor(c, invoiceId), billing.refundablePayments(c, invoiceId));
        });
    }

    /** Adds a service charge (laundry, minibar, extra bed) to an unpaid invoice. */
    public Invoice addCharge(long invoiceId, String description, int quantity, BigDecimal unitPrice)
            throws HotelException {
        auth.require(Permission.INVOICE_MANAGE);
        return Database.transact(c -> {
            Invoice inv = billing.findById(c, invoiceId).orElseThrow(() -> new ValidationException("Invoice not found"));
            InvoiceItem item = new InvoiceItem(InvoiceItem.Type.SERVICE, description, quantity,
                    Money.of(unitPrice), null, null);
            inv.addItem(item);
            billing.insertItem(c, invoiceId, item);
            billing.saveTotals(c, inv);
            audit.record(c, "CHARGE_ADDED", "INVOICE", invoiceId, description + " " + item.lineTotal());
            return inv;
        });
    }

    /** Records a payment. The amount cannot exceed the balance due (Invoice.applyPayment). */
    public Invoice recordPayment(long invoiceId, PaymentMethod method, BigDecimal amount, String reference)
            throws HotelException {
        auth.require(Permission.PAYMENT_MANAGE);
        long userId = SessionContext.require().getUser().getId();
        return Database.transact(c -> {
            Invoice inv = billing.findById(c, invoiceId).orElseThrow(() -> new ValidationException("Invoice not found"));
            Payment payment = PaymentFactory.create(method, invoiceId, Money.of(amount), reference);
            payment.process();
            inv.applyPayment(payment.getAmount());
            billing.insertPayment(c, payment, userId);
            billing.saveTotals(c, inv);
            audit.record(c, "PAYMENT_RECORDED", "INVOICE", invoiceId, payment.describe());
            return inv;
        });
    }

    /** Refunds part or all of one payment. A reason is required. The refund cannot exceed what is left on that payment. */
    public Invoice refund(long invoiceId, long paymentId, BigDecimal amount, String reason) throws HotelException {
        auth.require(Permission.REFUND_MANAGE);
        long userId = SessionContext.require().getUser().getId();
        return Database.transact(c -> {
            Invoice inv = billing.findById(c, invoiceId).orElseThrow(() -> new ValidationException("Invoice not found"));
            Money requested = Money.of(amount);
            PaymentRow source = billing.refundablePayments(c, invoiceId).stream()
                    .filter(p -> p.id() == paymentId).findFirst()
                    .orElseThrow(() -> new PaymentFailedException("This payment cannot be refunded"));
            if (requested.compareTo(source.amount()) > 0) {
                throw new PaymentFailedException("Refund is more than the refundable amount on this payment ("
                        + source.amount().format() + ")");
            }
            Refund refund = new Refund(paymentId, invoiceId, requested, reason);
            inv.applyRefund(requested);
            billing.insertRefund(c, paymentId, invoiceId, refund, userId);
            billing.saveTotals(c, inv);
            audit.record(c, "REFUND", "INVOICE", invoiceId, requested + " refunded: " + refund.getReason());
            return inv;
        });
    }

    /** Refunds need the payment list, so the screen calls this to show what can be refunded. */
    public List<PaymentRow> refundable(long invoiceId) throws HotelException {
        auth.require(Permission.REFUND_MANAGE);
        return Database.read(c -> billing.refundablePayments(c, invoiceId));
    }

    static boolean isSettled(Invoice inv) {
        return inv.getStatus() == InvoiceStatus.PAID;
    }
}
