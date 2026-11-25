package com.hotelmanagement.repository;

import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.operations.Reservation;
import com.hotelmanagement.model.operations.ReservationStatus;
import com.hotelmanagement.model.value.DateRange;
import com.hotelmanagement.model.value.Money;

import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Reservations, their rooms and their room-nights. Writes are called inside a
 * service transaction that has already locked the rooms (ADR-0002).
 */
public final class ReservationRepository {

    /** Row for the reservations table screen. */
    public record Summary(long id, String confirmationNumber, String guestName, String rooms,
                          LocalDate checkIn, LocalDate checkOut, ReservationStatus status) {
    }

    /** Number of room-nights already held in the range for the given rooms. Used for the conflict check. */
    public int countHeldNights(Connection c, List<Long> roomIds, DateRange range) throws SQLException {
        if (roomIds.isEmpty()) {
            return 0;
        }
        String placeholders = roomIds.stream().map(id -> "?").collect(Collectors.joining(","));
        // FOR SHARE is a locking read: it sees the latest committed nights, not the snapshot taken
        // earlier in the transaction. Without it, a booking that waited for the room lock could miss
        // the winner's nights and fail on the primary key instead of being refused cleanly.
        String sql = "SELECT COUNT(*) FROM room_nights WHERE room_id IN (" + placeholders + ")"
                + " AND stay_date >= ? AND stay_date < ? FOR SHARE";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            int i = 1;
            for (Long id : roomIds) {
                ps.setLong(i++, id);
            }
            ps.setDate(i++, Date.valueOf(range.getStart()));
            ps.setDate(i, Date.valueOf(range.getEnd()));
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        }
    }

    /** Inserts the reservation, its rooms and its room-nights. Returns the new id. */
    public long insert(Connection c, Reservation r, long createdBy, Money discountAmount) throws SQLException {
        String sql = """
                INSERT INTO reservations (confirmation_number, guest_id, check_in_date, check_out_date, status,
                       adults, children, discount_type, discount_value, discount_amount, special_requests, created_by)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """;
        try (PreparedStatement ps = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            ps.setString(1, "TMP-" + System.nanoTime());   // replaced below with the id-based number
            ps.setLong(2, r.getGuestId());
            ps.setDate(3, Date.valueOf(r.getStay().getStart()));
            ps.setDate(4, Date.valueOf(r.getStay().getEnd()));
            ps.setString(5, r.getStatus().name());
            ps.setInt(6, r.getAdults());
            ps.setInt(7, r.getChildren());
            ps.setString(8, r.getDiscountType().name());
            ps.setBigDecimal(9, r.getDiscountValue());
            ps.setBigDecimal(10, discountAmount.toBigDecimal());
            ps.setString(11, r.getSpecialRequests());
            ps.setLong(12, createdBy);
            ps.executeUpdate();
            long id;
            try (ResultSet keys = ps.getGeneratedKeys()) {
                keys.next();
                id = keys.getLong(1);
            }
            r.setId(id);
        }
        try (PreparedStatement ps = c.prepareStatement(
                "UPDATE reservations SET confirmation_number = CONCAT('HMS-', DATE_FORMAT(CURDATE(), '%Y%m%d'), '-', LPAD(id, 4, '0')) WHERE id = ?")) {
            ps.setLong(1, r.getId());
            ps.executeUpdate();
        }
        insertRooms(c, r);
        insertNights(c, r.getId(), r.getRooms().stream().map(Reservation.RoomLine::roomId).toList(), r.getStay());
        return r.getId();
    }

    public void updateStatus(Connection c, long reservationId, ReservationStatus status, String cancellationReason)
            throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "UPDATE reservations SET status = ?, cancellation_reason = ? WHERE id = ?")) {
            ps.setString(1, status.name());
            ps.setString(2, cancellationReason);
            ps.setLong(3, reservationId);
            ps.executeUpdate();
        }
    }

    /** Moves the stay to new dates: rewrites the reservation and its room-nights. Availability must be checked first. */
    public void replaceStay(Connection c, long reservationId, DateRange range) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "UPDATE reservations SET check_in_date = ?, check_out_date = ? WHERE id = ?")) {
            ps.setDate(1, Date.valueOf(range.getStart()));
            ps.setDate(2, Date.valueOf(range.getEnd()));
            ps.setLong(3, reservationId);
            ps.executeUpdate();
        }
        releaseNights(c, reservationId);
        List<Long> roomIds = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT room_id FROM reservation_rooms WHERE reservation_id = ?")) {
            ps.setLong(1, reservationId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    roomIds.add(rs.getLong(1));
                }
            }
        }
        insertNights(c, reservationId, roomIds, range);
    }

    public void releaseNights(Connection c, long reservationId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("DELETE FROM room_nights WHERE reservation_id = ?")) {
            ps.setLong(1, reservationId);
            ps.executeUpdate();
        }
    }

    public Optional<Reservation> findById(Connection c, long id) throws SQLException, ValidationException {
        return load(c, "r.id = ?", id);
    }

    public Optional<Reservation> findByConfirmation(Connection c, String confirmation)
            throws SQLException, ValidationException {
        return load(c, "r.confirmation_number = ?", confirmation);
    }

    public List<Reservation> findByGuest(Connection c, long guestId) throws SQLException, ValidationException {
        List<Reservation> list = new ArrayList<>();
        for (long id : idsWhere(c, "r.guest_id = ?", guestId)) {
            findById(c, id).ifPresent(list::add);
        }
        return list;
    }

    /** Table rows for the reservations screen. Filters are optional. */
    public List<Summary> list(Connection c, ReservationStatus status, String text)
            throws SQLException {
        String sql = """
                SELECT r.id, r.confirmation_number, g.full_name, r.check_in_date, r.check_out_date, r.status,
                       (SELECT GROUP_CONCAT(rm.room_number ORDER BY rm.room_number SEPARATOR ', ')
                          FROM reservation_rooms rr JOIN rooms rm ON rm.id = rr.room_id
                         WHERE rr.reservation_id = r.id) AS rooms
                  FROM reservations r JOIN guests g ON g.id = r.guest_id
                 WHERE (? IS NULL OR r.status = ?)
                   AND (? IS NULL OR r.confirmation_number LIKE ? OR g.full_name LIKE ?)
                 ORDER BY r.check_in_date DESC, r.id DESC
                 LIMIT 500
                """;
        String like = text == null || text.isBlank() ? null : "%" + text.trim() + "%";
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            String s = status == null ? null : status.name();
            ps.setString(1, s);
            ps.setString(2, s);
            ps.setString(3, like);
            ps.setString(4, like);
            ps.setString(5, like);
            List<Summary> out = new ArrayList<>();
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    out.add(new Summary(rs.getLong("id"), rs.getString("confirmation_number"),
                            rs.getString("full_name"), rs.getString("rooms"),
                            rs.getDate("check_in_date").toLocalDate(), rs.getDate("check_out_date").toLocalDate(),
                            ReservationStatus.valueOf(rs.getString("status"))));
                }
            }
            return out;
        }
    }

    public void recordCheckIn(Connection c, long reservationId, long userId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO check_ins (reservation_id, checked_in_by, id_verified) VALUES (?, ?, 1)")) {
            ps.setLong(1, reservationId);
            ps.setLong(2, userId);
            ps.executeUpdate();
        }
    }

    public void recordCheckOut(Connection c, long reservationId, long invoiceId, long userId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO check_outs (reservation_id, invoice_id, checked_out_by) VALUES (?, ?, ?)")) {
            ps.setLong(1, reservationId);
            ps.setLong(2, invoiceId);
            ps.setLong(3, userId);
            ps.executeUpdate();
        }
    }

    /** The reservation that holds the room tonight, if any (used to post room-service charges). */
    public Optional<Long> activeReservationForRoomToday(Connection c, long roomId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement("""
                SELECT rn.reservation_id FROM room_nights rn
                  JOIN reservations r ON r.id = rn.reservation_id
                 WHERE rn.room_id = ? AND rn.stay_date = CURDATE() AND r.status = 'CHECKED_IN'
                 LIMIT 1
                """)) {
            ps.setLong(1, roomId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? Optional.of(rs.getLong(1)) : Optional.empty();
            }
        }
    }

    /** Confirmed bookings whose arrival date has passed without check-in. */
    public List<Long> overdueArrivals(Connection c) throws SQLException {
        List<Long> ids = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT id FROM reservations WHERE status = 'CONFIRMED' AND check_in_date < CURDATE()");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next()) {
                ids.add(rs.getLong(1));
            }
        }
        return ids;
    }

    private void insertRooms(Connection c, Reservation r) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO reservation_rooms (reservation_id, room_id, nightly_rate) VALUES (?, ?, ?)")) {
            for (Reservation.RoomLine line : r.getRooms()) {
                ps.setLong(1, r.getId());
                ps.setLong(2, line.roomId());
                ps.setBigDecimal(3, line.nightlyRate().toBigDecimal());
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }

    private void insertNights(Connection c, long reservationId, List<Long> roomIds, DateRange range)
            throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO room_nights (room_id, stay_date, reservation_id) VALUES (?, ?, ?)")) {
            for (Long roomId : roomIds) {
                for (LocalDate d = range.getStart(); d.isBefore(range.getEnd()); d = d.plusDays(1)) {
                    ps.setLong(1, roomId);
                    ps.setDate(2, Date.valueOf(d));
                    ps.setLong(3, reservationId);
                    ps.addBatch();
                }
            }
            ps.executeBatch();
        }
    }

    private List<Long> idsWhere(Connection c, String where, Object value) throws SQLException {
        List<Long> ids = new ArrayList<>();
        try (PreparedStatement ps = c.prepareStatement("SELECT r.id FROM reservations r WHERE " + where
                + " ORDER BY r.check_in_date DESC")) {
            ps.setObject(1, value);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    ids.add(rs.getLong(1));
                }
            }
        }
        return ids;
    }

    private Optional<Reservation> load(Connection c, String where, Object value)
            throws SQLException, ValidationException {
        String sql = """
                SELECT r.id, r.confirmation_number, r.guest_id, r.check_in_date, r.check_out_date, r.status,
                       r.adults, r.children, r.discount_type, r.discount_value, r.special_requests,
                       r.cancellation_reason, r.created_at
                  FROM reservations r WHERE
                """ + where;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setObject(1, value);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) {
                    return Optional.empty();
                }
                Reservation r = new Reservation(rs.getString("confirmation_number"), rs.getLong("guest_id"),
                        new DateRange(rs.getDate("check_in_date").toLocalDate(),
                                rs.getDate("check_out_date").toLocalDate()));
                r.setId(rs.getLong("id"));
                r.setCreatedAt(rs.getTimestamp("created_at").toLocalDateTime());
                r.restoreStatus(ReservationStatus.valueOf(rs.getString("status")));
                r.setGuests(rs.getInt("adults"), rs.getInt("children"));
                r.setDiscount(Reservation.DiscountType.valueOf(rs.getString("discount_type")),
                        rs.getBigDecimal("discount_value"));
                r.setSpecialRequests(rs.getString("special_requests"));
                r.setCancellationReason(rs.getString("cancellation_reason"));
                r.restoreRooms(loadRooms(c, r.getId()));
                return Optional.of(r);
            }
        }
    }

    private List<Reservation.RoomLine> loadRooms(Connection c, long reservationId) throws SQLException {
        List<Reservation.RoomLine> lines = new ArrayList<>();
        String sql = """
                SELECT rr.room_id, rm.room_number, rr.nightly_rate
                  FROM reservation_rooms rr JOIN rooms rm ON rm.id = rr.room_id
                 WHERE rr.reservation_id = ? ORDER BY rm.room_number
                """;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            ps.setLong(1, reservationId);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    lines.add(new Reservation.RoomLine(rs.getLong("room_id"), rs.getString("room_number"),
                            Money.of(rs.getBigDecimal("nightly_rate"))));
                }
            }
        }
        return lines;
    }
}
