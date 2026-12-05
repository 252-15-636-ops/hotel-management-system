package com.hotelmanagement.model;

/**
 * Every permission checked by the application. Codes match permissions.code in
 * the database (02_reference_data.sql). AuthorizationService checks these.
 */
public enum Permission {
    USER_MANAGE,
    SETTINGS_MANAGE,
    SETTINGS_VIEW,
    DASHBOARD_VIEW,
    ROOM_VIEW,
    ROOM_MANAGE,
    ROOM_STATUS_UPDATE,
    GUEST_VIEW,
    GUEST_MANAGE,
    RESERVATION_VIEW,
    RESERVATION_MANAGE,
    CHECKIN_CHECKOUT,
    INVOICE_VIEW,
    INVOICE_MANAGE,
    PAYMENT_MANAGE,
    REFUND_MANAGE,
    FINANCE_VIEW,
    HOUSEKEEPING_MANAGE,
    HOUSEKEEPING_OWN,
    MAINTENANCE_REPORT,
    MAINTENANCE_MANAGE,
    MENU_MANAGE,
    RESTAURANT_ORDER,
    STAFF_MANAGE,
    SALARY_VIEW,
    INVENTORY_MANAGE,
    REPORT_VIEW,
    REPORT_EXPORT,
    AUDIT_VIEW;

    /**
     * True if this code is a desktop permission. Codes added by the web portal (WEB_...) are not
     * desktop permissions, so the desktop app ignores them instead of failing.
     */
    public static boolean isKnown(String code) {
        for (Permission p : values()) {
            if (p.name().equals(code)) {
                return true;
            }
        }
        return false;
    }
}
