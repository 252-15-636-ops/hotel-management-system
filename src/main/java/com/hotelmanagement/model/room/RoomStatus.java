package com.hotelmanagement.model.room;

import java.util.EnumSet;
import java.util.Set;

/**
 * Room lifecycle with validated transitions (Phase 1, section 8.3).
 * The transition table lives here, in one place, so every caller uses the same rules.
 */
public enum RoomStatus {
    AVAILABLE,
    RESERVED,
    OCCUPIED,
    CLEANING,
    MAINTENANCE;

    private Set<RoomStatus> allowedNext;

    static {
        AVAILABLE.allowedNext = EnumSet.of(RESERVED, OCCUPIED, MAINTENANCE);
        RESERVED.allowedNext = EnumSet.of(OCCUPIED, AVAILABLE, MAINTENANCE);
        OCCUPIED.allowedNext = EnumSet.of(CLEANING, MAINTENANCE);
        CLEANING.allowedNext = EnumSet.of(AVAILABLE, MAINTENANCE);
        MAINTENANCE.allowedNext = EnumSet.of(AVAILABLE, CLEANING);
    }

    /** Staying in the same status is always allowed (a no-op). */
    public boolean canTransitionTo(RoomStatus next) {
        return next == this || allowedNext.contains(next);
    }

    public Set<RoomStatus> allowedTransitions() {
        return EnumSet.copyOf(allowedNext);
    }
}
