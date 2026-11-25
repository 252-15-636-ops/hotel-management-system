package com.hotelmanagement.model.contract;

import com.hotelmanagement.model.value.Money;

/** Something that carries a monetary amount that settles an invoice. Implemented by Payment. */
public interface Payable {

    Money getAmount();

    /** Short description for receipts and audit entries. */
    String describe();
}
