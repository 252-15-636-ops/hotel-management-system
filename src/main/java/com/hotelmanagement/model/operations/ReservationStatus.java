package com.hotelmanagement.model.operations;

import java.util.EnumSet;
import java.util.Set;

/** Reservation lifecycle. Codes match reservations.status in the database. */
public enum ReservationStatus {
    PENDING,
    CONFIRMED,
    CHECKED_IN,
    CHECKED_OUT,
    CANCELLED,
    NO_SHOW;

    private static final Set<ReservationStatus> ACTIVE =
            EnumSet.of(PENDING, CONFIRMED, CHECKED_IN);

    /** Active reservations hold their room-nights and block other bookings. */
    public boolean isActive() {
        return ACTIVE.contains(this);
    }

    /** Allowed moves: CONFIRMED to CHECKED_IN or CANCELLED or NO_SHOW; CHECKED_IN to CHECKED_OUT. */
    public boolean canMoveTo(ReservationStatus next) {
        switch (this) {
            case PENDING:
                return next == CONFIRMED || next == CANCELLED;
            case CONFIRMED:
                return next == CHECKED_IN || next == CANCELLED || next == NO_SHOW;
            case CHECKED_IN:
                return next == CHECKED_OUT;
            default:
                return false;
        }
    }
}
