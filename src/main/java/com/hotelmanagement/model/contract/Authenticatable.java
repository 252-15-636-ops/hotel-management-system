package com.hotelmanagement.model.contract;

/** Something that can sign in: a staff user. Implemented by User (and its role subclasses). */
public interface Authenticatable {

    String getUsername();

    boolean isActive();

    /** True when the account is locked after too many failed attempts. */
    boolean isLocked(java.time.LocalDateTime now);
}
