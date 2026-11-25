package com.hotelmanagement.repository;

import com.hotelmanagement.config.DatabaseConfig;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Database test against the real MySQL schema. It is skipped automatically when
 * the credentials file is missing, so the build still passes on a machine
 * without MySQL.
 */
class ConnectionManagerDbTest {

    private static ConnectionManager manager;

    @BeforeAll
    static void setUp() throws Exception {
        Path settings = Path.of(System.getProperty("user.home"), ".hotel-management", "db.properties");
        Assumptions.assumeTrue(Files.exists(settings), "No db.properties found; skipping database test");
        manager = ConnectionManager.initialise(DatabaseConfig.load());
    }

    @AfterAll
    static void tearDown() {
        ConnectionManager.shutdown();
    }

    @Test
    void poolConnectsToHotelDatabase() throws Exception {
        assertTrue(manager.isHealthy());
        try (Connection c = manager.getConnection();
             Statement s = c.createStatement();
             ResultSet rs = s.executeQuery("SELECT DATABASE()")) {
            assertTrue(rs.next());
            assertEquals("hotel_management", rs.getString(1));
        }
    }

    @Test
    void sampleDataIsPresent() throws Exception {
        try (Connection c = manager.getConnection();
             Statement s = c.createStatement();
             ResultSet rs = s.executeQuery("SELECT COUNT(*) FROM rooms")) {
            assertTrue(rs.next());
            assertEquals(32, rs.getInt(1), "Sample data loads 32 rooms (database/03_sample_data.sql)");
        }
    }
}
