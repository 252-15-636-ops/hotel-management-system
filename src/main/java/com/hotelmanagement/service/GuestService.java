package com.hotelmanagement.service;

import com.hotelmanagement.exception.HotelException;
import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.Permission;
import com.hotelmanagement.model.operations.Guest;
import com.hotelmanagement.repository.Database;
import com.hotelmanagement.repository.GuestRepository;
import com.hotelmanagement.security.AuthorizationService;

import java.util.List;
import java.util.Optional;

/** Guest registration, profile editing and search (FR-04). */
public final class GuestService {

    private final GuestRepository guests = new GuestRepository();
    private final AuthorizationService auth;
    private final AuditService audit;

    public GuestService(AuthorizationService auth, AuditService audit) {
        this.auth = auth;
        this.audit = audit;
    }

    public List<Guest> search(String text) throws HotelException {
        auth.require(Permission.GUEST_VIEW);
        return Database.read(c -> guests.search(c, text));
    }

    public Optional<Guest> find(long id) throws HotelException {
        auth.require(Permission.GUEST_VIEW);
        return Database.read(c -> guests.findById(c, id));
    }

    public Guest register(String fullName, String phone, String email, String address, String nationality,
                          Guest.IdType idType, String idNumber) throws HotelException {
        auth.require(Permission.GUEST_MANAGE);
        Guest g = new Guest(fullName, phone);
        g.setEmail(email);
        g.setAddress(address);
        g.setNationality(nationality);
        g.setIdentity(idType, idNumber);
        return Database.transact(c -> {
            guests.insert(c, g);
            audit.record(c, "GUEST_REGISTERED", "GUEST", g.getId(), g.getFullName());
            return g;
        });
    }

    public void update(Guest g) throws HotelException {
        auth.require(Permission.GUEST_MANAGE);
        Database.transact(c -> {
            guests.update(c, g);
            audit.record(c, "GUEST_UPDATED", "GUEST", g.getId(), g.getFullName());
            return null;
        });
    }

    /** A guest's stays and unpaid balance (FR-04: guest history and outstanding balances). */
    public record History(List<com.hotelmanagement.model.operations.Reservation> stays,
                          com.hotelmanagement.model.value.Money outstanding) {
    }

    public History history(long guestId) throws HotelException {
        auth.require(Permission.GUEST_VIEW);
        return Database.read(c -> new History(
                new com.hotelmanagement.repository.ReservationRepository().findByGuest(c, guestId),
                guests.outstandingBalance(c, guestId)));
    }

    /** Refuses deletion-like actions while the guest owes money (Phase 1, FR-04). */
    public void requireNoOpenBalance(long guestId) throws HotelException {
        boolean owing = Database.read(c -> guests.hasOpenBalance(c, guestId));
        if (owing) {
            throw new ValidationException("This guest has an unpaid balance. Settle it before this change.");
        }
    }
}
