package com.hotelmanagement.model.operations;

import com.hotelmanagement.exception.InvalidReservationException;
import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.BaseEntity;
import com.hotelmanagement.model.value.DateRange;
import com.hotelmanagement.model.value.Money;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Reservation aggregate: one guest, one date range, one or more rooms.
 * Owns its status transitions (ReservationStatus.canMoveTo) and its discount rules.
 */
public final class Reservation extends BaseEntity {

    public enum DiscountType { NONE, PERCENT, FIXED }

    /** A room held by this reservation, with the rate locked at booking time. */
    public record RoomLine(long roomId, String roomNumber, Money nightlyRate) {
    }

    private final String confirmationNumber;
    private final long guestId;
    private DateRange stay;
    private ReservationStatus status = ReservationStatus.CONFIRMED;
    private int adults = 1;
    private int children;
    private DiscountType discountType = DiscountType.NONE;
    private BigDecimal discountValue = BigDecimal.ZERO;
    private String specialRequests;
    private String cancellationReason;
    private final List<RoomLine> rooms = new ArrayList<>();

    public Reservation(String confirmationNumber, long guestId, DateRange stay) {
        this.confirmationNumber = confirmationNumber;
        this.guestId = guestId;
        this.stay = stay;
    }

    public String getConfirmationNumber() {
        return confirmationNumber;
    }

    public long getGuestId() {
        return guestId;
    }

    public DateRange getStay() {
        return stay;
    }

    /** Changes dates. Allowed only before check-in. */
    public void changeStay(DateRange newStay) throws InvalidReservationException {
        if (status != ReservationStatus.PENDING && status != ReservationStatus.CONFIRMED) {
            throw new InvalidReservationException("Dates can only be changed before check-in (status is " + status + ")");
        }
        this.stay = newStay;
    }

    public ReservationStatus getStatus() {
        return status;
    }

    public void moveTo(ReservationStatus next) throws InvalidReservationException {
        if (!status.canMoveTo(next)) {
            throw new InvalidReservationException("A reservation cannot move from " + status + " to " + next);
        }
        this.status = next;
    }

    /** Loads a status from the database without transition checks. */
    public void restoreStatus(ReservationStatus status) {
        this.status = status;
    }

    public void cancel(String reason) throws InvalidReservationException, ValidationException {
        if (reason == null || reason.isBlank()) {
            throw new ValidationException("A cancellation reason is required");
        }
        moveTo(ReservationStatus.CANCELLED);
        this.cancellationReason = reason.trim();
    }

    public int getAdults() {
        return adults;
    }

    public void setGuests(int adults, int children) throws ValidationException {
        if (adults < 1 || adults > 20 || children < 0 || children > 20) {
            throw new ValidationException("Adults must be 1 to 20 and children 0 to 20");
        }
        this.adults = adults;
        this.children = children;
    }

    public int getChildren() {
        return children;
    }

    public DiscountType getDiscountType() {
        return discountType;
    }

    public BigDecimal getDiscountValue() {
        return discountValue;
    }

    /** Discount as a percentage (0 to 100) or a fixed amount, applied to the room charge. */
    public void setDiscount(DiscountType type, BigDecimal value) throws ValidationException {
        if (type == null || value == null || value.signum() < 0) {
            throw new ValidationException("Discount must be a type and a value of zero or more");
        }
        if (type == DiscountType.PERCENT && value.compareTo(BigDecimal.valueOf(100)) > 0) {
            throw new ValidationException("A percentage discount cannot exceed 100");
        }
        this.discountType = type;
        this.discountValue = value;
    }

    /** Discount in money for a given room charge. Never more than the charge itself. */
    public Money discountFor(Money roomCharge) {
        Money discount = switch (discountType) {
            case NONE -> Money.ZERO;
            case PERCENT -> roomCharge.percent(discountValue);
            case FIXED -> Money.of(discountValue);
        };
        return discount.compareTo(roomCharge) > 0 ? roomCharge : discount;
    }

    public String getSpecialRequests() {
        return specialRequests;
    }

    public void setSpecialRequests(String specialRequests) throws ValidationException {
        if (specialRequests != null && specialRequests.length() > 500) {
            throw new ValidationException("Special requests must be 500 characters or fewer");
        }
        this.specialRequests = (specialRequests == null || specialRequests.isBlank()) ? null : specialRequests.trim();
    }

    public String getCancellationReason() {
        return cancellationReason;
    }

    public void setCancellationReason(String cancellationReason) {
        this.cancellationReason = cancellationReason;
    }

    public List<RoomLine> getRooms() {
        return Collections.unmodifiableList(rooms);
    }

    public void addRoom(RoomLine line) throws InvalidReservationException {
        for (RoomLine existing : rooms) {
            if (existing.roomId() == line.roomId()) {
                throw new InvalidReservationException("Room " + line.roomNumber() + " is already in this booking");
            }
        }
        rooms.add(line);
    }

    /** Used by repositories when loading rooms. */
    public void restoreRooms(List<RoomLine> lines) {
        rooms.clear();
        rooms.addAll(lines);
    }

    /** Room charge before discount and tax: nights x sum of nightly rates. */
    public Money roomCharge() {
        Money perNight = Money.ZERO;
        for (RoomLine line : rooms) {
            perNight = perNight.add(line.nightlyRate());
        }
        return perNight.multiply(stay.nights());
    }

    /** Estimate shown at booking time (tax is added at invoice time). */
    public Money estimateBeforeTax() {
        Money charge = roomCharge();
        return charge.subtract(discountFor(charge));
    }

    public boolean holdsNights() {
        return status.isActive() || status == ReservationStatus.CHECKED_OUT;
    }
}
