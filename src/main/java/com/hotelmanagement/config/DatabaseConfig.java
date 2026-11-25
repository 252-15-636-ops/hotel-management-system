package com.hotelmanagement.config;

import com.hotelmanagement.exception.DatabaseOperationException;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;

/**
 * Immutable database connection settings.
 *
 * Credentials are read from a file outside the source tree (never committed):
 *   1. Path in the system property "hms.config" if set
 *   2. %USERPROFILE%\.hotel-management\db.properties
 *   3. Environment variables HMS_DB_URL, HMS_DB_USER, HMS_DB_PASSWORD
 *
 * Encapsulation: fields are private final, set only through the constructor,
 * and validated before the object exists.
 */
public final class DatabaseConfig {

    static final String KEY_URL = "db.url";
    static final String KEY_USER = "db.user";
    static final String KEY_PASSWORD = "db.password";

    private final String url;
    private final String user;
    private final String password;

    public DatabaseConfig(String url, String user, String password) {
        this.url = requireText(url, "db.url");
        this.user = requireText(user, "db.user");
        if (password == null) {
            throw new IllegalArgumentException("db.password must be set (may be empty only for local test DBs)");
        }
        this.password = password;
        if (!this.url.startsWith("jdbc:mysql://")) {
            throw new IllegalArgumentException("db.url must start with jdbc:mysql://");
        }
    }

    public String getUrl() {
        return url;
    }

    public String getUser() {
        return user;
    }

    public String getPassword() {
        return password;
    }

    /** Loads configuration using the lookup order documented on this class. */
    public static DatabaseConfig load() throws DatabaseOperationException {
        String override = System.getProperty("hms.config");
        if (override != null && !override.isBlank()) {
            return fromFile(Path.of(override));
        }

        Path defaultFile = defaultConfigFile();
        if (Files.exists(defaultFile)) {
            return fromFile(defaultFile);
        }

        String envUrl = System.getenv("HMS_DB_URL");
        if (envUrl != null && !envUrl.isBlank()) {
            return new DatabaseConfig(envUrl,
                    valueOrEmpty(System.getenv("HMS_DB_USER")),
                    valueOrEmpty(System.getenv("HMS_DB_PASSWORD")));
        }

        throw new DatabaseOperationException(
                "Database settings not found. Create " + defaultFile + " (see database/README.md).");
    }

    /** Reads a properties file. Package-private so tests can call it with a temp file. */
    static DatabaseConfig fromFile(Path file) throws DatabaseOperationException {
        Properties props = new Properties();
        try (InputStream in = Files.newInputStream(file)) {
            props.load(in);
        } catch (IOException e) {
            throw new DatabaseOperationException("Cannot read database settings file: " + file, e);
        }
        try {
            return new DatabaseConfig(
                    props.getProperty(KEY_URL),
                    props.getProperty(KEY_USER),
                    props.getProperty(KEY_PASSWORD));
        } catch (IllegalArgumentException e) {
            throw new DatabaseOperationException("Invalid database settings in " + file + ": " + e.getMessage(), e);
        }
    }

    static Path defaultConfigFile() {
        String home = System.getProperty("user.home");
        return Path.of(home, ".hotel-management", "db.properties");
    }

    private static String requireText(String value, String key) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(key + " must not be blank");
        }
        return value.trim();
    }

    private static String valueOrEmpty(String value) {
        return value == null ? "" : value;
    }

    /** Never print the password. */
    @Override
    public String toString() {
        return "DatabaseConfig[url=" + url + ", user=" + user + ", password=****]";
    }
}
