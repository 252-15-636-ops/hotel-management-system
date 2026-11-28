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

import java.io.IOException;
import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Room catalogue, amenities, photos, availability search and status changes (FR-03, FR-05). */
public final class RoomService {

    /** Folder under the working directory where room photos are copied. */
    static final Path PHOTO_DIR = Path.of("uploads", "rooms");
    private static final long MAX_PHOTO_BYTES = 5L * 1024 * 1024;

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
        return Database.read(c -> {
            List<Room> list = rooms.findAll(c, includeInactive);
            rooms.attachAmenities(c, list);
            return list;
        });
    }

    /** Rooms free for every night of the stay. Maintenance and inactive rooms are excluded. */
    public List<Room> searchAvailable(DateRange stay, RoomCategory category, int guests) throws HotelException {
        auth.require(Permission.ROOM_VIEW);
        return Database.read(c -> rooms.findAvailable(c, stay, category, guests));
    }

    /** Amenity names already used in the hotel, for suggestions. */
    public List<String> amenityCatalogue() throws HotelException {
        auth.require(Permission.ROOM_VIEW);
        return Database.read(rooms::amenityCatalogue);
    }

    public Room add(String roomNumber, RoomCategory category, int floor, BigDecimal price, int capacity,
                    String bedConfiguration, String description, List<String> amenities) throws HotelException {
        auth.require(Permission.ROOM_MANAGE);
        Room room = RoomFactory.create(category, roomNumber, floor, Money.of(price));
        room.setCapacity(capacity);
        room.setBedConfiguration(bedConfiguration);
        room.setDescription(description);
        room.setAmenities(cleanAmenities(amenities));
        return Database.transact(c -> {
            if (rooms.findByNumber(c, roomNumber).isPresent()) {
                throw new ValidationException("Room " + roomNumber + " already exists");
            }
            long typeId = rooms.roomTypeId(c, category);
            rooms.insert(c, room, typeId);
            rooms.saveAmenities(c, room.getId(), room.getAmenities());
            audit.record(c, "ROOM_ADDED", "ROOM", room.getId(), roomNumber + " " + category);
            return room;
        });
    }

    public void update(long roomId, BigDecimal price, int capacity, String bedConfiguration, String description,
                       boolean active, List<String> amenities) throws HotelException {
        auth.require(Permission.ROOM_MANAGE);
        List<String> names = cleanAmenities(amenities);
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
            rooms.saveAmenities(c, roomId, names);
            audit.record(c, "ROOM_UPDATED", "ROOM", roomId, "Room " + room.getRoomNumber()
                    + " price " + room.getPricePerNight() + " active " + active);
            return null;
        });
    }

    /**
     * Copies a photo into uploads/rooms and records it against the room. Only JPG and PNG
     * files up to 5 MB are accepted.
     */
    public Path addPhoto(long roomId, Path source, String caption) throws HotelException {
        auth.require(Permission.ROOM_MANAGE);
        String name = source.getFileName().toString().toLowerCase(Locale.ROOT);
        String ext = name.endsWith(".jpg") || name.endsWith(".jpeg") ? ".jpg"
                : name.endsWith(".png") ? ".png" : null;
        if (ext == null) {
            throw new ValidationException("Photos must be JPG or PNG files");
        }
        long size;
        try {
            size = Files.size(source);
        } catch (IOException e) {
            throw new ValidationException("Cannot read the selected photo");
        }
        if (size > MAX_PHOTO_BYTES) {
            throw new ValidationException("Photos must be 5 MB or smaller");
        }
        Path target = PHOTO_DIR.resolve(roomId + "-" + UUID.randomUUID() + ext);
        try {
            Files.createDirectories(PHOTO_DIR);
            Files.copy(source, target, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            throw new ValidationException("Could not save the photo: " + e.getMessage());
        }
        String relative = target.toString().replace('\\', '/');
        Database.transact(c -> {
            rooms.insertImage(c, roomId, relative, caption);
            audit.record(c, "ROOM_PHOTO_ADDED", "ROOM", roomId, relative);
            return null;
        });
        return target;
    }

    public List<Path> photos(long roomId) throws HotelException {
        auth.require(Permission.ROOM_VIEW);
        return Database.read(c -> rooms.imagePaths(c, roomId).stream().map(p -> Path.of(p)).toList());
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

    /** Trims, drops blanks and removes duplicates while keeping order. */
    static List<String> cleanAmenities(List<String> raw) {
        if (raw == null) {
            return List.of();
        }
        return raw.stream().filter(s -> s != null && !s.isBlank()).map(String::trim)
                .distinct().toList();
    }

    /** True when any room-night from today onward is held (checked over a five-year horizon). */
    private boolean holdsFutureNights(java.sql.Connection c, long roomId) throws java.sql.SQLException, ValidationException {
        DateRange horizon = new DateRange(LocalDate.now(), LocalDate.now().plusYears(5));
        return reservations.countHeldNights(c, List.of(roomId), horizon) > 0;
    }
}
