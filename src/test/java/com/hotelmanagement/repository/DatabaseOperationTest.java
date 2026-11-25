package com.hotelmanagement.repository;

import com.hotelmanagement.exception.DatabaseOperationException;
import com.hotelmanagement.support.TestDb;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

import static org.junit.jupiter.api.Assertions.*;

/** Database error handling: SQL errors become readable messages and the transaction is rolled back. */
class DatabaseOperationTest {

    @Test
    void duplicateKeyMapsToPlainMessage() {
        assertTrue(Database.friendly(new SQLException("Duplicate entry", "23000", 1062)).contains("already exists"));
    }

    @Test
    void missingLinkMapsToPlainMessage() {
        assertTrue(Database.friendly(new SQLException("fk", "23000", 1452)).contains("linked record"));
    }

    @Test
    void unknownErrorDoesNotLeakSqlText() {
        String message = Database.friendly(new SQLException("SELECT secret FROM users", "42000", 9999));
        assertFalse(message.contains("secret"));
    }

    @BeforeAll
    static void setUp() throws Exception {
        Assumptions.assumeTrue(TestDb.available(), "No database credentials; skipping");
        TestDb.init();
    }

    @Test
    void failedTransactionIsRolledBackAndReportedClearly() throws Exception {
        int before = countRoles();
        DatabaseOperationException e = assertThrows(DatabaseOperationException.class, () ->
                Database.transact(c -> {
                    try (PreparedStatement ps = c.prepareStatement(
                            "INSERT INTO roles (code, name) VALUES ('TEST_ROLE_ROLLBACK', 'temp')")) {
                        ps.executeUpdate();
                    }
                    try (PreparedStatement ps = c.prepareStatement(
                            "INSERT INTO roles (code, name) VALUES ('ADMIN', 'duplicate')")) {
                        ps.executeUpdate();
                    }
                    return null;
                }));
        assertTrue(e.userMessage().contains("already exists"), e.userMessage());
        assertEquals(before, countRoles(), "the first insert must be rolled back");
    }

    private static int countRoles() throws Exception {
        return Database.read(c -> {
            try (PreparedStatement ps = c.prepareStatement("SELECT COUNT(*) FROM roles");
                 ResultSet rs = ps.executeQuery()) {
                rs.next();
                return rs.getInt(1);
            }
        });
    }
}
