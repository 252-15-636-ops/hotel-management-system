package com.hotelmanagement.model.room;

/** Room categories from Phase 1 FR-03. Codes match room_types.code in the database. */
public enum RoomCategory {
    STANDARD("Standard"),
    DELUXE("Deluxe"),
    SUPER_DELUXE("Super Deluxe"),
    EXECUTIVE("Executive"),
    SUITE("Suite"),
    PRESIDENTIAL_SUITE("Presidential Suite");

    private final String displayName;

    RoomCategory(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return displayName;
    }

    public static RoomCategory fromCode(String code) {
        return valueOf(code);
    }
}
