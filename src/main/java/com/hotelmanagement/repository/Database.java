package com.hotelmanagement.repository;

import com.hotelmanagement.exception.DatabaseOperationException;
import com.hotelmanagement.exception.HotelException;

import java.sql.Connection;
import java.sql.SQLException;

/**
 * Runs database work with correct connection handling.
 *
 *  - read(...)     : one pooled connection, auto-commit, closed afterwards.
 *  - transact(...) : one connection, one transaction. Commit on success, rollback on
 *                    any exception. Domain exceptions (HotelException) pass through unchanged;
 *                    SQL errors become DatabaseOperationException.
 *
 * Services decide transaction boundaries by choosing transact(); repositories
 * never open or commit transactions themselves (ADR-0002, NFR-04).
 */
public final class Database {

    private Database() {
    }

    @FunctionalInterface
    public interface Work<T> {
        T run(Connection connection) throws Exception;
    }

    public static <T> T read(Work<T> work) throws HotelException {
        try (Connection c = ConnectionManager.getInstance().getConnection()) {
            return work.run(c);
        } catch (HotelException e) {
            throw e;
        } catch (SQLException e) {
            throw new DatabaseOperationException(friendly(e), e);
        } catch (Exception e) {
            throw new DatabaseOperationException("Unexpected error: " + e.getMessage(), e);
        }
    }

    public static <T> T transact(Work<T> work) throws HotelException {
        try (Connection c = ConnectionManager.getInstance().getConnection()) {
            boolean previousAutoCommit = c.getAutoCommit();
            c.setAutoCommit(false);
            try {
                T result = work.run(c);
                c.commit();
                return result;
            } catch (HotelException e) {
                rollbackQuietly(c);
                throw e;
            } catch (SQLException e) {
                rollbackQuietly(c);
                throw new DatabaseOperationException(friendly(e), e);
            } catch (Exception e) {
                rollbackQuietly(c);
                throw new DatabaseOperationException("Unexpected error: " + e.getMessage(), e);
            } finally {
                c.setAutoCommit(previousAutoCommit);
            }
        } catch (SQLException e) {
            throw new DatabaseOperationException(friendly(e), e);
        }
    }

    /**
     * Reads a BIGINT UNSIGNED column that may be NULL. Connector/J returns BigInteger for
     * unsigned columns through getObject, so this reads a long and checks for NULL instead.
     */
    public static Long longOrNull(java.sql.ResultSet rs, String column) throws SQLException {
        long value = rs.getLong(column);
        return rs.wasNull() ? null : value;
    }

    public static Long longOrNull(java.sql.ResultSet rs, int index) throws SQLException {
        long value = rs.getLong(index);
        return rs.wasNull() ? null : value;
    }

    private static void rollbackQuietly(Connection c) {
        try {
            c.rollback();
        } catch (SQLException ignored) {
            // The original failure is the one the caller needs to see.
        }
    }

    /** Converts common MySQL errors into text a user can act on. */
    static String friendly(SQLException e) {
        return switch (e.getErrorCode()) {
            case 1062 -> "This record already exists (duplicate value).";
            case 1452 -> "A linked record does not exist, so the change was refused.";
            case 1451 -> "This record is used elsewhere and cannot be deleted.";
            case 3819, 4025 -> "A value breaks a database rule: " + e.getMessage();
            default -> "Database error. Details were written to the log.";
        };
    }
}
