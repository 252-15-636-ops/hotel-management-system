package com.hotelmanagement.model.billing;

/** Payment methods from Phase 1 FR-07. Codes match payments.method in the database. */
public enum PaymentMethod {
    CASH("Cash"),
    CARD("Card"),
    BANK_TRANSFER("Bank Transfer"),
    MOBILE_FINANCIAL("Mobile Financial Services");

    private final String displayName;

    PaymentMethod(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }
}
