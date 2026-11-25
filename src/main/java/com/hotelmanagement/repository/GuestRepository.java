package com.hotelmanagement.repository;

import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.operations.Guest;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/** Guest profiles. Search runs in SQL with LIKE and bound parameters (NFR-06). */
public final class GuestRepository {

    private static final String SELECT = """
            SELECT id, full_name, phone, email, address, nationality, id_type, id_number, created_at
              FROM guests
            """;

    public List<Guest> search(Connection c, String text) throws SQLException, ValidationException {
        String like = "%" + (text == null ? "" : text.trim()) + "%";
        String sql = SELECT + """
                 WHERE full_name LIKE ? OR phone LIKE ? OR email LIKE ? OR id_number LIKE ?
                 ORDER BY full_name
                 LIMIT 200
                """;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            for (int i = 1; i <= 4; i++) {
                ps.setString(i, like);
            }
            return read(ps.executeQuery());
        }
    }

    public Optional<Guest> findById(Connection c, long id) throws SQLException, ValidationException {
        try (PreparedStatement ps = c.prepareStatement(SELECT + " WHERE id = ?")) {
            ps.setLong(1, id);
            List<Guest> list = read(ps.executeQuery());
            return list.stream().findFirst();
        }
    }

    public long insert(Connection c, Guest g) throws SQLException {
        String sql = """
                INSERT INTO guests (full_name, phone, email, address, nationality, id_type, id_number)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """;
        try (PreparedStatement ps = c.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            bind(ps, g);
            ps.executeUpdate();
            try (ResultSet keys = ps.getGeneratedKeys()) {
                keys.next();
                g.setId(keys.getLong(1));
            }
            return g.getId();
        }
    }

    public void update(Connection c, Guest g) throws SQLException {
        String sql = """
                UPDATE guests SET full_name = ?, phone = ?, email = ?, address = ?, nationality = ?,
                       id_type = ?, id_number = ?
                 WHERE id = ?
                """;
        try (PreparedStatement ps = c.prepareStatement(sql)) {
            bind(ps, g);
            ps.setLong(8, g.getId());
            ps.executeUpdate();
        }
    }

    /** True when the guest has an invoice that is not fully paid or voided. */
    public boolean hasOpenBalance(Connection c, long guestId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT COUNT(*) FROM invoices WHERE guest_id = ? AND status IN ('OPEN','PARTIALLY_PAID')")) {
            ps.setLong(1, guestId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1) > 0;
            }
        }
    }

    /** Sum of unpaid balances on open invoices for this guest. */
    public com.hotelmanagement.model.value.Money outstandingBalance(Connection c, long guestId) throws SQLException {
        try (PreparedStatement ps = c.prepareStatement(
                "SELECT COALESCE(SUM(balance_due), 0) FROM invoices WHERE guest_id = ? AND status IN ('OPEN','PARTIALLY_PAID')")) {
            ps.setLong(1, guestId);
            try (ResultSet rs = ps.executeQuery()) {
                rs.next();
                return com.hotelmanagement.model.value.Money.of(rs.getBigDecimal(1));
            }
        }
    }

    private void bind(PreparedStatement ps, Guest g) throws SQLException {
        ps.setString(1, g.getFullName());
        ps.setString(2, g.getPhone());
        ps.setString(3, g.getEmail());
        ps.setString(4, g.getAddress());
        ps.setString(5, g.getNationality());
        ps.setString(6, g.getIdType() == null ? null : g.getIdType().name());
        ps.setString(7, g.getIdNumber());
    }

    private List<Guest> read(ResultSet rs) throws SQLException, ValidationException {
        List<Guest> guests = new ArrayList<>();
        try (rs) {
            while (rs.next()) {
                Guest g = new Guest(rs.getString("full_name"), rs.getString("phone"));
                g.setId(rs.getLong("id"));
                g.setEmail(rs.getString("email"));
                g.setAddress(rs.getString("address"));
                g.setNationality(rs.getString("nationality"));
                String type = rs.getString("id_type");
                g.restoreIdentity(type == null ? null : Guest.IdType.valueOf(type), rs.getString("id_number"));
                g.setCreatedAt(rs.getTimestamp("created_at").toLocalDateTime());
                guests.add(g);
            }
        }
        return guests;
    }
}
