package com.hotelmanagement.repository;

import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.room.Room;
import com.hotelmanagement.model.room.RoomCategory;
import com.hotelmanagement.model.room.RoomFactory;
import com.hotelmanagement.model.room.RoomStatus;
import com.hotelmanagement.model.value.DateRange;
import com.hotelmanagement.model.value.Money;

import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/** Room queries and writes. Availability is checked against room_nights (ADR-0002). */
public final class RoomRepository {

    private static final String SELECT_ROOM = """
            SELECT r.id, r.room_number, r.floor, rt.code AS category_code, r.capacity,
                   r.bed_configuration, r.price_per_night, r.status, r.active, r.description, r.created_at
              FROM rooms r JOIN room_types rt ON rt.id = r.room_type_id
            """;

    public List<Room> findAll(Connection c, boolean includeInactive) throws SQLException, ValidationException {
        String sql = SELECT_ROOM + (includeInactive ? "" : " WHERE r.active = 1") + " ORDER BY r.room_number";
        return query(c, sql);
    }

    public Optional<Room> findById(Connection c, long id) throws SQLException, ValidationException {
        List<Room> rooms = query(c, SELECT_ROOM + " WHERE r.id = ?", id);
        return rooms.stream().findFirst();
    }

    public Optional<Room> findByNumber(Connection c, String roomNumber) throws SQLException, ValidationException {
        return query(c, SELECT_ROOM + " WHERE r.room_number = ?", roomNumber).stream().findFirst();
    }

    /**
     * Rooms free for every night in the range. Excludes inactive rooms, rooms under
     * maintenance, and rooms with any room-night in the range.
     */
    public List<Room> findAvailable(Connection c, DateRange range, RoomCategory category, int minCapacity)
            throws SQLException, ValidationException {
        String sql = SELECT_ROOM + """
                 WHERE r.active = 1
                   AND r.status <> 'MAINTENANCE'
                   AND r.capacity >= ?
                   AND (? IS NULL OR rt.code = ?)
                   AND NOT EXISTS (
                         SELECT 1 FROM room_nights n
                          WHERE n.room_id = r.id AND n.stay_date >= ? AND n.stay_date < ?)
                 ORDER BY r.room_number
                """;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            String code = category == null ? null : category.name();
            ps.setInt(1, minCapacity);
            ps.setString(2, code);
            ps.setString(3, code);
            ps.setDate(4, Date.valueOf(range.getStart()));
            ps.setDate(5, Date.valueOf(range.getEnd()));
            return readRooms(ps.executeQuery());
        }
    }

    /**
     * Locks the given room rows until the transaction ends. Rows are locked in ascending
     * id order to avoid deadlocks between concurrent bookings (ADR-0002).
     */
    public void lockForBooking(Connection c, List<Long> roomIds) throws SQLException {
        List<Long> ordered = roomIds.stream().sorted().distinct().collect(Collectors.toList());
        String placeholders = ordered.stream().map(id -> "?").collect(Collectors.joining(","));
        String sql = "SELECT id FROM rooms WHERE id IN (" + placeholders + ") ORDER BY id FOR UPDATE";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            for (int i = 0; i < ordered.size(); i++) {
                ps.setLong(i + 1, ordered.get(i));
            }
            try (ResultSet rs = ps.executeQuery()) {
                int locked = 0;
                while (rs.next()) {
                    locked++;
                }
                if (locked != ordered.size()) {
                    throw new SQLException("One or more rooms no longer exist", "45000", 1001);
                }
            }
        }
    }

    public void updateStatus(Connection c, long roomId, RoomStatus status) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("UPDATE rooms SET status = ? WHERE id = ?")) {
            ps.setString(1, status.name());
            ps.setLong(2, roomId);
            ps.executeUpdate();
        }
    }

    public void setActive(Connection c, long roomId, boolean active) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("UPDATE rooms SET active = ? WHERE id = ?")) {
            ps.setBoolean(1, active);
            ps.setLong(2, roomId);
            ps.executeUpdate();
        }
    }

    public long insert(Connection c, Room room, long roomTypeId) throws SQLException {
        String sql = """
                INSERT INTO rooms (room_number, floor, room_type_id, capacity, bed_configuration,
                                   price_per_night, status, active, description)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
        try (PreparedStatement ps = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, room.getRoomNumber());
            ps.setInt(2, room.getFloor());
            ps.setLong(3, roomTypeId);
            ps.setInt(4, room.getCapacity());
            ps.setString(5, room.getBedConfiguration());
            ps.setBigDecimal(6, room.getPricePerNight().toBigDecimal());
            ps.setString(7, room.getStatus().name());
            ps.setBoolean(8, room.isActive());
            ps.setString(9, room.getDescription());
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                keys.next();
                room.setId(keys.getLong(1));
                return room.getId();
            }
        }
    }

    public void update(Connection c, Room room, long roomTypeId) throws SQLException {
        String sql = """
                UPDATE rooms SET room_number = ?, floor = ?, room_type_id = ?, capacity = ?,
                       bed_configuration = ?, price_per_night = ?, active = ?, description = ?
                 WHERE id = ?
                """;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setString(1, room.getRoomNumber());
            ps.setInt(2, room.getFloor());
            ps.setLong(3, roomTypeId);
            ps.setInt(4, room.getCapacity());
            ps.setString(5, room.getBedConfiguration());
            ps.setBigDecimal(6, room.getPricePerNight().toBigDecimal());
            ps.setBoolean(7, room.isActive());
            ps.setString(8, room.getDescription());
            ps.setLong(9, room.getId());
            ps.executeUpdate();
        }
    }

    public long roomTypeId(Connection c, RoomCategory category) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("SELECT id FROM room_types WHERE code = ?")) {
            ps.setString(1, category.name());
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getLong(1);
            }
        }
    }

    /** Room counts by status for the dashboard. Every status is present, even at zero. */
    public Map<RoomStatus, Integer> countByStatus(Connection c) throws SQLException {
        Map<RoomStatus, Integer> counts = new EnumMap<>(RoomStatus.class);
        for (RoomStatus s : RoomStatus.values()) {
            counts.put(s, 0);
        }
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT status, COUNT(*) FROM rooms WHERE active = 1 GROUP BY status");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                counts.put(RoomStatus.valueOf(rs.getString(1)), rs.getInt(2));
            }
        }
        return counts;
    }

    /** Fills in the amenities of each room with one query. */
    public void attachAmenities(Connection c, List<Room> rooms) throws SQLException {
        Map<Long, List<String>> byRoom = new java.util.HashMap<>();
        try (PreparedStatement ps = c.prepareStatement("""
                SELECT m.room_id, a.name FROM room_amenity_map m JOIN room_amenities a ON a.id = m.amenity_id
                 ORDER BY a.name
                """); ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                byRoom.computeIfAbsent(rs.getLong(1), k -> new ArrayList<>()).add(rs.getString(2));
            }
        }
        for (Room room : rooms) {
            room.setAmenities(byRoom.getOrDefault(room.getId(), List.of()));
        }
    }

    /** Replaces a room's amenities. Unknown names are added to the catalogue first. */
    public void saveAmenities(Connection c, long roomId, List<String> names) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("DELETE FROM room_amenity_map WHERE room_id = ?")) {
            ps.setLong(1, roomId);
            ps.executeUpdate();
        }
        for (String name : names) {
            try (PreparedStatement ps = c.prepareStatement("INSERT IGNORE INTO room_amenities (name) VALUES (?)")) {
                ps.setString(1, name);
                ps.executeUpdate();
            }
            try (PreparedStatement ps = c.prepareStatement("""
                    INSERT IGNORE INTO room_amenity_map (room_id, amenity_id)
                    SELECT ?, id FROM room_amenities WHERE name = ?
                    """)) {
                ps.setLong(1, roomId);
                ps.setString(2, name);
                ps.executeUpdate();
            }
        }
    }

    /** Names in the amenity catalogue, for suggestions. */
    public List<String> amenityCatalogue(Connection c) throws SQLException {
        List<String> names = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement("SELECT name FROM room_amenities ORDER BY name");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                names.add(rs.getString(1));
            }
        }
        return names;
    }

    public void insertImage(Connection c, long roomId, String filePath, String caption) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO room_images (room_id, file_path, caption, sort_order) "
                        + "VALUES (?, ?, ?, (SELECT COALESCE(MAX(i.sort_order), 0) + 1 FROM room_images i WHERE i.room_id = ?))")) {
            ps.setLong(1, roomId);
            ps.setString(2, filePath);
            ps.setString(3, caption);
            ps.setLong(4, roomId);
            ps.executeUpdate();
        }
    }

    public List<String> imagePaths(Connection c, long roomId) throws SQLException {
        List<String> paths = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT file_path FROM room_images WHERE room_id = ? ORDER BY sort_order")) {
            ps.setLong(1, roomId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    paths.add(rs.getString(1));
                }
            }
        }
        return paths;
    }

    private List<Room> query(Connection c, String sql, Object... params) throws SQLException, ValidationException {
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            for (int i = 0; i < params.length; i++) {
                ps.setObject(i + 1, params[i]);
            }
            return readRooms(ps.executeQuery());
        }
    }

    private List<Room> readRooms(ResultSet rs) throws SQLException, ValidationException {
        List<Room> rooms = new ArrayList<>();
        try (rs) {
            while (rs.next()) {
                RoomCategory category = RoomCategory.fromCode(rs.getString("category_code"));
                Room room = RoomFactory.create(category, rs.getString("room_number"), rs.getInt("floor"),
                        Money.of(rs.getBigDecimal("price_per_night")));
                room.setId(rs.getLong("id"));
                room.setCapacity(rs.getInt("capacity"));
                room.setBedConfiguration(rs.getString("bed_configuration"));
                room.restoreStatus(RoomStatus.valueOf(rs.getString("status")));
                room.setActive(rs.getBoolean("active"));
                room.setDescription(rs.getString("description"));
                room.setCreatedAt(rs.getTimestamp("created_at").toLocalDateTime());
                rooms.add(room);
            }
        }
        return rooms;
    }
}
