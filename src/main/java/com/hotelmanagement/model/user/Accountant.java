package com.hotelmanagement.model.user;

import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.Role;

/** Finance: invoices, payments, refunds and financial reports. */
public final class Accountant extends User {

    public Accountant(String username, String fullName) throws ValidationException {
        super(Role.ACCOUNTANT, username, fullName);
    }

    @Override
    public String dashboardTitle() {
        return "Finance overview";
    }

    @Override
    public String describeDuties() {
        return "Records payments and refunds, tracks income and expenses, issues financial reports.";
    }
}
