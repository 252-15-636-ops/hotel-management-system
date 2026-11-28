package com.hotelmanagement.model.room;

import com.hotelmanagement.exception.InvalidRoomStatusTransitionException;
import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.BaseEntity;
import com.hotelmanagement.model.value.Money;

/**
 * Abstract room. Each category has a subclass (Standard, Deluxe, ... Presidential Suite)
 * that supplies its category and default bed setup. Status changes are validated
 * here, so no caller can skip the transition rules (Phase 1, section 8.3).
 */
public abstract class Room extends BaseEntity {

    private String roomNumber;
    private int floor;
    private int capacity;
    private String bedConfiguration;
    private Money pricePerNight;
    private RoomStatus status = RoomStatus.AVAILABLE;
    private boolean active = true;
    private String description;
    private java.util.List<String> amenities = new java.util.ArrayList<>();

    protected Room(String roomNumber, int floor, Money pricePerNight) throws ValidationException {
        setRoomNumber(roomNumber);
        setFloor(floor);
        setPricePerNight(pricePerNight);
        this.capacity = 2;
        this.bedConfiguration = defaultBedConfiguration();
    }

    /** Category this subclass represents. */
    public abstract RoomCategory getCategory();

    /** Bed setup used when the staff member does not enter one. */
    protected abstract String defaultBedConfiguration();

    public String getRoomNumber() {
        return roomNumber;
    }

    public void setRoomNumber(String roomNumber) throws ValidationException {
        if (roomNumber == null || !roomNumber.matches("\\d{3,4}")) {
            throw new ValidationException("Room number must be 3 or 4 digits, for example 101 or 1204");
        }
        this.roomNumber = roomNumber;
    }

    public int getFloor() {
        return floor;
    }

    public void setFloor(int floor) throws ValidationException {
        if (floor < 0 || floor > 60) {
            throw new ValidationException("Floor must be between 0 and 60");
        }
        this.floor = floor;
    }

    public int getCapacity() {
        return capacity;
    }

    public void setCapacity(int capacity) throws ValidationException {
        if (capacity < 1 || capacity > 10) {
            throw new ValidationException("Capacity must be between 1 and 10 guests");
        }
        this.capacity = capacity;
    }

    public String getBedConfiguration() {
        return bedConfiguration;
    }

    public void setBedConfiguration(String bedConfiguration) {
        this.bedConfiguration = (bedConfiguration == null || bedConfiguration.isBlank())
                ? defaultBedConfiguration() : bedConfiguration.trim();
    }

    public Money getPricePerNight() {
        return pricePerNight;
    }

    public void setPricePerNight(Money pricePerNight) throws ValidationException {
        if (pricePerNight == null || pricePerNight.isNegative()) {
            throw new ValidationException("Price per night must be zero or more");
        }
        this.pricePerNight = pricePerNight;
    }

    /** Nightly rate for a stay. Subclasses may override for category-specific pricing. */
    public Money nightlyRate() {
        return pricePerNight;
    }

    public RoomStatus getStatus() {
        return status;
    }

    /** Moves the room to a new status if the transition table allows it. */
    public void changeStatus(RoomStatus next) throws InvalidRoomStatusTransitionException {
        if (next == null) {
            throw new InvalidRoomStatusTransitionException("A target room status is required");
        }
        if (!status.canTransitionTo(next)) {
            throw new InvalidRoomStatusTransitionException(
                    "Room " + roomNumber + " cannot move from " + status + " to " + next);
        }
        this.status = next;
    }

    /** Loads a status read from the database without applying transition rules. */
    public void restoreStatus(RoomStatus status) {
        this.status = status;
    }

    public boolean isActive() {
        return active;
    }

    public void setActive(boolean active) {
        this.active = active;
    }

    /** Amenity names such as "Wi-Fi" and "Mini bar". Read-only for callers; use setAmenities. */
    public java.util.List<String> getAmenities() {
        return java.util.Collections.unmodifiableList(amenities);
    }

    public void setAmenities(java.util.List<String> names) {
        this.amenities = new java.util.ArrayList<>(names);
    }

    public String getDescription() {
        return description;
    }

    public void setDescription(String description) {
        this.description = description;
    }

    @Override
    public String toString() {
        return roomNumber + " " + getCategory().getDisplayName();
    }
}
