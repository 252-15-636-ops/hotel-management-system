package com.hotelmanagement.service;

import com.hotelmanagement.exception.HotelException;
import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.Permission;
import com.hotelmanagement.model.room.Room;
import com.hotelmanagement.model.room.RoomCategory;
import com.hotelmanagement.model.room.RoomFactory;
import com.hotelmanagement.model.room.RoomStatus;
import com.hotelmanagement.model.value.DateRange;
import com.hotelmanagement.model.value.Money;
import com.hotelmanagement.repository.Database;
import com.hotelmanagement.repository.ReservationRepository;
import com.hotelmanagement.repository.RoomRepository;
import com.hotelmanagement.security.AuthorizationService;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/** Room catalogue, availability search and status changes (FR-03, FR-05). */
public final class RoomService {

    private final RoomRepository rooms = new RoomRepository();
    private final ReservationRepository reservations = new ReservationRepository();
    private final AuthorizationService auth;
    private final AuditService audit;

    public RoomService(AuthorizationService auth, AuditService audit) {
        this.auth = auth;
        this.audit = audit;
    }

    public List<Room> list(boolean includeInactive) throws HotelException {
        auth.require(Permission.ROOM_VIEW);
        return Database.read(c -> rooms.findAll(c, includeInactive));
    }

    /** Rooms free for every night of the stay. Maintenance and inactive rooms are excluded. */
    public List<Room> searchAvailable(DateRange stay, RoomCategory category, int guests) throws HotelException {
        auth.require(Permission.ROOM_VIEW);
        return Database.read(c -> rooms.findAvailable(c, stay, category, guests));
    }

    public Room add(String roomNumber, RoomCategory category, int floor, BigDecimal price, int capacity,
                    String bedConfiguration, String description) throws HotelException {
        auth.require(Permission.ROOM_MANAGE);
        Room room = RoomFactory.create(category, roomNumber, floor, Money.of(price));
        room.setCapacity(capacity);
        room.setBedConfiguration(bedConfiguration);
        room.setDescription(description);
        return Database.transact(c -> {
            if (rooms.findByNumber(c, roomNumber).isPresent()) {
                throw new ValidationException("Room " + roomNumber + " already exists");
            }
            long typeId = rooms.roomTypeId(c, category);
            rooms.insert(c, room, typeId);
            audit.record(c, "ROOM_ADDED", "ROOM", room.getId(), roomNumber + " " + category);
            return room;
        });
    }

    public void update(long roomId, BigDecimal price, int capacity, String bedConfiguration, String description,
                       boolean active) throws HotelException {
        auth.require(Permission.ROOM_MANAGE);
        Database.transact(c -> {
            Room room = rooms.findById(c, roomId).orElseThrow(() -> new ValidationException("Room not found"));
            room.setCapacity(capacity);
            room.setPricePerNight(Money.of(price));
            room.setBedConfiguration(bedConfiguration);
            room.setDescription(description);
            if (!active && room.isActive() && holdsFutureNights(c, roomId)) {
                throw new ValidationException("Room " + room.getRoomNumber() + " has future bookings and cannot be deactivated");
            }
            room.setActive(active);
            rooms.update(c, room, rooms.roomTypeId(c, room.getCategory()));
            audit.record(c, "ROOM_UPDATED", "ROOM", roomId, "Room " + room.getRoomNumber()
                    + " price " + room.getPricePerNight() + " active " + active);
            return null;
        });
    }

    /** Moves a room to a new status. The transition table is enforced by Room.changeStatus. */
    public void changeStatus(long roomId, RoomStatus next) throws HotelException {
        auth.require(Permission.ROOM_STATUS_UPDATE);
        Database.transact(c -> {
            Room room = rooms.findById(c, roomId).orElseThrow(() -> new ValidationException("Room not found"));
            RoomStatus from = room.getStatus();
            room.changeStatus(next);
            rooms.updateStatus(c, roomId, next);
            audit.record(c, "ROOM_STATUS", "ROOM", roomId, room.getRoomNumber() + " " + from + " -> " + next);
            return null;
        });
    }

    /** Room counts by status for the dashboard. */
    public java.util.Map<RoomStatus, Integer> countByStatus() throws HotelException {
        auth.require(Permission.ROOM_VIEW);
        return Database.read(rooms::countByStatus);
    }

    /** True when any room-night from today onward is held (checked over a five-year horizon). */
    private boolean holdsFutureNights(java.sql.Connection c, long roomId) throws java.sql.SQLException, ValidationException {
        DateRange horizon = new DateRange(LocalDate.now(), LocalDate.now().plusYears(5));
        return reservations.countHeldNights(c, List.of(roomId), horizon) > 0;
    }
}
