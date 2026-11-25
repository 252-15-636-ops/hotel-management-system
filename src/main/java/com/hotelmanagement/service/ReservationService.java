package com.hotelmanagement.service;

import com.hotelmanagement.exception.HotelException;
import com.hotelmanagement.exception.InvalidReservationException;
import com.hotelmanagement.exception.RoomNotAvailableException;
import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.Permission;
import com.hotelmanagement.model.operations.Reservation;
import com.hotelmanagement.model.operations.ReservationStatus;
import com.hotelmanagement.model.room.Room;
import com.hotelmanagement.model.room.RoomStatus;
import com.hotelmanagement.model.value.DateRange;
import com.hotelmanagement.repository.Database;
import com.hotelmanagement.repository.GuestRepository;
import com.hotelmanagement.repository.ReservationRepository;
import com.hotelmanagement.repository.RoomRepository;
import com.hotelmanagement.security.AuthorizationService;
import com.hotelmanagement.security.SessionContext;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Booking, cancellation and date changes. Booking is the critical path for ADR-0002:
 * rooms are locked, the overlap is checked, and the rows are written in one transaction.
 */
public final class ReservationService {

    /** Everything the booking form collects. */
    public record BookingRequest(long guestId, DateRange stay, List<Long> roomIds, int adults, int children,
                                 Reservation.DiscountType discountType, java.math.BigDecimal discountValue,
                                 String specialRequests) {
    }

    private final ReservationRepository reservations = new ReservationRepository();
    private final RoomRepository rooms = new RoomRepository();
    private final GuestRepository guests = new GuestRepository();
    private final AuthorizationService auth;
    private final AuditService audit;

    public ReservationService(AuthorizationService auth, AuditService audit) {
        this.auth = auth;
        this.audit = audit;
    }

    public List<ReservationRepository.Summary> list(ReservationStatus status, String text) throws HotelException {
        auth.require(Permission.RESERVATION_VIEW);
        return Database.read(c -> reservations.list(c, status, text));
    }

    public Optional<Reservation> find(long id) throws HotelException {
        auth.require(Permission.RESERVATION_VIEW);
        return Database.read(c -> reservations.findById(c, id));
    }

    public Optional<Reservation> findByConfirmation(String confirmation) throws HotelException {
        auth.require(Permission.RESERVATION_VIEW);
        return Database.read(c -> reservations.findByConfirmation(c, confirmation));
    }

    /**
     * Creates a confirmed reservation. Throws RoomNotAvailableException when any room is
     * already held for any night of the stay. The check runs after the rows are locked.
     */
    public Reservation book(BookingRequest req) throws HotelException {
        auth.require(Permission.RESERVATION_MANAGE);
        long userId = SessionContext.require().getUser().getId();

        return Database.transact(c -> {
            validateRequest(req);
            if (guests.findById(c, req.guestId()).isEmpty()) {
                throw new ValidationException("Guest not found. Register the guest first.");
            }

            // 1. Lock the rooms in id order (ADR-0002, step 1).
            rooms.lockForBooking(c, req.roomIds());

            // 2. Check every requested room-night (ADR-0002, step 2).
            int held = reservations.countHeldNights(c, req.roomIds(), req.stay());
            if (held > 0) {
                throw new RoomNotAvailableException("One or more rooms are already booked for "
                        + req.stay() + ". Choose other dates or rooms.");
            }

            // 3. Build the aggregate from current room data (rates are locked here).
            Reservation r = new Reservation("TMP", req.guestId(), req.stay());
            r.setGuests(req.adults(), req.children());
            r.setDiscount(req.discountType(), req.discountValue());
            r.setSpecialRequests(req.specialRequests());
            int roomCount = req.roomIds().size();
            int perRoomNeeded = (req.adults() + req.children() + roomCount - 1) / roomCount;   // rounded up
            for (Long roomId : req.roomIds()) {
                Room room = rooms.findById(c, roomId)
                        .orElseThrow(() -> new ValidationException("Room " + roomId + " no longer exists"));
                if (!room.isActive() || room.getStatus() == RoomStatus.MAINTENANCE) {
                    throw new RoomNotAvailableException("Room " + room.getRoomNumber() + " is not open for booking");
                }
                if (room.getCapacity() < perRoomNeeded) {
                    throw new InvalidReservationException("Room " + room.getRoomNumber()
                            + " holds " + room.getCapacity() + " guests; split the party across rooms");
                }
                r.addRoom(new Reservation.RoomLine(roomId, room.getRoomNumber(), room.nightlyRate()));
            }

            // 4. Write reservation, rooms and room-nights (ADR-0002, step 3).
            long id = reservations.insert(c, r, userId, r.discountFor(r.roomCharge()));
            audit.record(c, "RESERVATION_CREATED", "RESERVATION", id, req.stay() + " rooms " + req.roomIds());
            return reservations.findById(c, id).orElseThrow();
        });
    }

    /** Cancels a reservation and releases its nights. Rooms that were reserved return to AVAILABLE. */
    public void cancel(long reservationId, String reason) throws HotelException {
        auth.require(Permission.RESERVATION_MANAGE);
        Database.transact(c -> {
            Reservation r = reservations.findById(c, reservationId)
                    .orElseThrow(() -> new ValidationException("Reservation not found"));
            r.cancel(reason);
            reservations.updateStatus(c, reservationId, ReservationStatus.CANCELLED, reason);
            reservations.releaseNights(c, reservationId);
            for (Reservation.RoomLine line : r.getRooms()) {
                Room room = rooms.findById(c, line.roomId()).orElseThrow();
                if (room.getStatus() == RoomStatus.RESERVED) {
                    rooms.updateStatus(c, line.roomId(), RoomStatus.AVAILABLE);
                }
            }
            audit.record(c, "RESERVATION_CANCELLED", "RESERVATION", reservationId, r.getConfirmationNumber() + ": " + reason);
            return null;
        });
    }

    /** Moves a confirmed stay to new dates, checking availability for the new range. */
    public void changeDates(long reservationId, DateRange newStay) throws HotelException {
        auth.require(Permission.RESERVATION_MANAGE);
        Database.transact(c -> {
            Reservation r = reservations.findById(c, reservationId)
                    .orElseThrow(() -> new ValidationException("Reservation not found"));
            r.changeStay(newStay);
            List<Long> roomIds = r.getRooms().stream().map(Reservation.RoomLine::roomId).toList();
            rooms.lockForBooking(c, roomIds);
            reservations.releaseNights(c, reservationId);          // free our own nights before checking
            if (reservations.countHeldNights(c, roomIds, newStay) > 0) {
                throw new RoomNotAvailableException("The rooms are not free for " + newStay + ".");
            }
            reservations.replaceStay(c, reservationId, newStay);
            audit.record(c, "RESERVATION_MODIFIED", "RESERVATION", reservationId, newStay.toString());
            return null;
        });
    }

    /** Marks confirmed bookings with a past arrival date as NO_SHOW and releases their rooms. Used by the nightly job. */
    public int markOverdueNoShows() throws HotelException {
        return Database.transact(c -> {
            int count = 0;
            for (Long id : reservations.overdueArrivals(c)) {
                Reservation r = reservations.findById(c, id).orElseThrow();
                r.moveTo(ReservationStatus.NO_SHOW);
                reservations.updateStatus(c, id, ReservationStatus.NO_SHOW, "Did not arrive");
                reservations.releaseNights(c, id);
                audit.recordSystem(c, "RESERVATION_NO_SHOW", r.getConfirmationNumber());
                count++;
            }
            return count;
        });
    }

    private void validateRequest(BookingRequest req) throws HotelException {
        if (req.stay().getStart().isBefore(LocalDate.now())) {
            throw new InvalidReservationException("Check-in date cannot be in the past");
        }
        if (req.roomIds() == null || req.roomIds().isEmpty()) {
            throw new InvalidReservationException("Select at least one room");
        }
        if (req.roomIds().size() != new ArrayList<>(req.roomIds()).stream().distinct().count()) {
            throw new InvalidReservationException("The same room cannot be selected twice");
        }
        if (req.adults() < 1) {
            throw new ValidationException("At least one adult is required");
        }
    }
}
