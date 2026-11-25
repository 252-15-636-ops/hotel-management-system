package com.hotelmanagement.model.billing;

/** Invoice states. Codes match invoices.status in the database. */
public enum InvoiceStatus {
    OPEN,
    PARTIALLY_PAID,
    PAID,
    VOID
}
