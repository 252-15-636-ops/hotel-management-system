package com.hotelmanagement.model;

/** The six roles from Phase 1 section 7. Codes match roles.code in the database. */
public enum Role {
    ADMIN("Administrator"),
    MANAGER("Manager"),
    RECEPTIONIST("Receptionist"),
    ACCOUNTANT("Accountant"),
    HOUSEKEEPING("Housekeeping Staff"),
    RESTAURANT("Restaurant Staff"),
    CUSTOMER("Customer");

    private final String displayName;

    Role(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }

    /** True if this code is one of the built-in desktop roles. Roles created on the web portal are not. */
    public static boolean isKnown(String code) {
        for (Role r : values()) {
            if (r.name().equals(code)) {
                return true;
            }
        }
        return false;
    }

    public static Role fromCode(String code) {
        for (Role r : values()) {
            if (r.name().equals(code)) {
                return r;
            }
        }
        throw new IllegalArgumentException("Unknown role code: " + code);
    }
}
