package com.hotelmanagement.security;

import com.hotelmanagement.exception.ValidationException;

/** Minimum password rules. Kept simple enough for front-desk staff to use daily. */
public final class PasswordPolicy {

    private PasswordPolicy() {
    }

    public static void check(String password) throws ValidationException {
        if (password == null || password.length() < 8) {
            throw new ValidationException("Password must be at least 8 characters");
        }
        if (password.length() > 72) {
            throw new ValidationException("Password must be 72 characters or fewer");
        }
        if (!password.matches(".*[A-Za-z].*") || !password.matches(".*\\d.*")) {
            throw new ValidationException("Password must contain at least one letter and one digit");
        }
    }
}
