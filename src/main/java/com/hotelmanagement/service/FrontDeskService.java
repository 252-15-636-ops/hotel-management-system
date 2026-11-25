package com.hotelmanagement.service;

import com.hotelmanagement.exception.HotelException;
import com.hotelmanagement.exception.InvalidReservationException;
import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.Permission;
import com.hotelmanagement.model.billing.Invoice;
import com.hotelmanagement.model.billing.InvoiceItem;
import com.hotelmanagement.model.operations.HousekeepingTask;
import com.hotelmanagement.model.operations.Reservation;
import com.hotelmanagement.model.operations.ReservationStatus;
import com.hotelmanagement.model.room.Room;
import com.hotelmanagement.model.room.RoomStatus;
import com.hotelmanagement.repository.BillingRepository;
import com.hotelmanagement.repository.Database;
import com.hotelmanagement.repository.GuestRepository;
import com.hotelmanagement.repository.HousekeepingRepository;
import com.hotelmanagement.repository.ReservationRepository;
import com.hotelmanagement.repository.RoomRepository;
import com.hotelmanagement.repository.SystemRepository;
import com.hotelmanagement.security.AuthorizationService;
import com.hotelmanagement.security.SessionContext;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * Check-in and check-out (FR-06). Each operation is one transaction, so a failed check-out
 * never leaves a room cleaned but unbilled, or billed but still occupied.
 */
public final class FrontDeskService {

    private final ReservationRepository reservations = new ReservationRepository();
    private final RoomRepository rooms = new RoomRepository();
    private final GuestRepository guests = new GuestRepository();
    private final BillingRepository billing = new BillingRepository();
    private final HousekeepingRepository housekeeping = new HousekeepingRepository();
    private final SystemRepository system = new SystemRepository();
    private final AuthorizationService auth;
    private final AuditService audit;

    public FrontDeskService(AuthorizationService auth, AuditService audit) {
        this.auth = auth;
        this.audit = audit;
    }

    /** Verifies the reservation and guest ID, assigns occupied status to the rooms, records the time. */
    public void checkIn(long reservationId) throws HotelException {
        auth.require(Permission.CHECKIN_CHECKOUT);
        long userId = SessionContext.require().getUser().getId();
        Database.transact(c -> {
            Reservation r = reservations.findById(c, reservationId)
                    .orElseThrow(() -> new ValidationException("Reservation not found"));
            if (r.getStatus() != ReservationStatus.CONFIRMED) {
                throw new InvalidReservationException("Only a confirmed reservation can be checked in (status is "
                        + r.getStatus() + ")");
            }
            if (r.getStay().getStart().isAfter(LocalDate.now())) {
                throw new InvalidReservationException("Check-in is allowed from " + r.getStay().getStart());
            }
            var guest = guests.findById(c, r.getGuestId()).orElseThrow();
            if (!guest.hasVerifiedIdentity()) {
                throw new ValidationException("Record the guest's passport or NID before check-in");
            }
            r.moveTo(ReservationStatus.CHECKED_IN);
            for (Reservation.RoomLine line : r.getRooms()) {
                Room room = rooms.findById(c, line.roomId()).orElseThrow();
                room.changeStatus(RoomStatus.OCCUPIED);
                rooms.updateStatus(c, line.roomId(), RoomStatus.OCCUPIED);
            }
            reservations.updateStatus(c, reservationId, ReservationStatus.CHECKED_IN, null);
            reservations.recordCheckIn(c, reservationId, userId);
            audit.record(c, "CHECK_IN", "RESERVATION", reservationId, r.getConfirmationNumber());
            return null;
        });
    }

    /**
     * Builds the final bill (room nights, discount, restaurant charges, tax), records the
     * check-out, moves the rooms to CLEANING and creates a cleaning task for each room.
     * Returns the invoice, which may still have a balance for the caller to collect.
     */
    public Invoice checkOut(long reservationId) throws HotelException {
        auth.require(Permission.CHECKIN_CHECKOUT);
        long userId = SessionContext.require().getUser().getId();
        return Database.transact(c -> {
            Reservation r = reservations.findById(c, reservationId)
                    .orElseThrow(() -> new ValidationException("Reservation not found"));
            r.moveTo(ReservationStatus.CHECKED_OUT);       // only CHECKED_IN may check out

            BigDecimal taxRate = SettingsService.taxRate(system.settings(c));
            var existingId = billing.findOpenInvoiceForRoomStay(c, reservationId);
            Invoice inv;
            boolean isNew;
            if (existingId.isPresent()) {
                inv = billing.findById(c, existingId.get()).orElseThrow();
                isNew = false;
            } else {
                inv = new Invoice("TMP", reservationId, r.getGuestId(), taxRate);
                billing.insertInvoice(c, inv, userId);
                isNew = true;
            }

            List<InvoiceItem> added = new java.util.ArrayList<>();
            boolean hasRoomCharges = inv.getItems().stream().anyMatch(i -> i.getType() == InvoiceItem.Type.ROOM);
            if (!hasRoomCharges) {
                long nights = r.getStay().nights();
                for (Reservation.RoomLine line : r.getRooms()) {
                    InvoiceItem item = new InvoiceItem(InvoiceItem.Type.ROOM,
                            "Room " + line.roomNumber() + ", " + nights + " night(s)",
                            (int) nights, line.nightlyRate(), line.roomId(), null);
                    inv.addItem(item);
                    added.add(item);
                }
            }
            inv.setDiscount(r.discountFor(r.roomCharge()));
            for (InvoiceItem item : added) {
                billing.insertItem(c, inv.getId(), item);
            }
            billing.saveTotals(c, inv);

            // Rooms: occupied to cleaning, and one cleaning task per room (Phase 1, section 8.1).
            for (Reservation.RoomLine line : r.getRooms()) {
                Room room = rooms.findById(c, line.roomId()).orElseThrow();
                room.changeStatus(RoomStatus.CLEANING);
                rooms.updateStatus(c, line.roomId(), RoomStatus.CLEANING);
                housekeeping.insertTask(c, line.roomId(), HousekeepingTask.Type.CLEANING, LocalDate.now(),
                        null, "Post check-out clean", userId);
            }

            reservations.updateStatus(c, reservationId, ReservationStatus.CHECKED_OUT, null);
            reservations.recordCheckOut(c, reservationId, inv.getId(), userId);
            audit.record(c, "CHECK_OUT", "INVOICE", inv.getId(),
                    r.getConfirmationNumber() + (isNew ? " new invoice" : " existing invoice") + ", balance " + inv.balanceDue());
            return billing.findById(c, inv.getId()).orElseThrow();
        });
    }
}
