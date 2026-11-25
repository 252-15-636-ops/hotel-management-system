package com.hotelmanagement.config;

import com.hotelmanagement.exception.DatabaseOperationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class DatabaseConfigTest {

    @Test
    void constructorAcceptsValidMySqlSettings() {
        DatabaseConfig config = new DatabaseConfig("jdbc:mysql://localhost:3306/hotel_management", "hms_app", "secret");
        assertEquals("hms_app", config.getUser());
        assertEquals("secret", config.getPassword());
    }

    @Test
    void constructorRejectsNonMySqlUrl() {
        assertThrows(IllegalArgumentException.class,
                () -> new DatabaseConfig("jdbc:postgresql://localhost/db", "u", "p"));
    }

    @Test
    void constructorRejectsBlankUser() {
        assertThrows(IllegalArgumentException.class,
                () -> new DatabaseConfig("jdbc:mysql://localhost/db", "  ", "p"));
    }

    @Test
    void toStringNeverShowsPassword() {
        DatabaseConfig config = new DatabaseConfig("jdbc:mysql://localhost/db", "u", "very-secret");
        assertFalse(config.toString().contains("very-secret"));
    }

    @Test
    void loadsFromPropertiesFile(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("db.properties");
        Files.writeString(file, """
                db.url=jdbc:mysql://localhost:3306/hotel_management
                db.user=hms_app
                db.password=pw123
                """);
        DatabaseConfig config = DatabaseConfig.fromFile(file);
        assertEquals("hms_app", config.getUser());
        assertEquals("pw123", config.getPassword());
    }

    @Test
    void missingKeyInFileIsReportedAsDatabaseOperationException(@TempDir Path dir) throws Exception {
        Path file = dir.resolve("db.properties");
        Files.writeString(file, "db.url=jdbc:mysql://localhost/db\n");
        assertThrows(DatabaseOperationException.class, () -> DatabaseConfig.fromFile(file));
    }

    @Test
    void missingFileIsReportedAsDatabaseOperationException(@TempDir Path dir) {
        assertThrows(DatabaseOperationException.class, () -> DatabaseConfig.fromFile(dir.resolve("none.properties")));
    }
}
