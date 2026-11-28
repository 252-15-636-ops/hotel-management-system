package com.hotelmanagement.service;

import com.hotelmanagement.exception.AuthorizationException;
import com.hotelmanagement.exception.ValidationException;
import com.hotelmanagement.model.Permission;
import com.hotelmanagement.model.Role;
import com.hotelmanagement.model.room.Room;
import com.hotelmanagement.repository.Database;
import com.hotelmanagement.support.TestDb;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

/** Room amenities, room photos and role permission management, against the real database. */
class RoomAndRoleAdminDbTest {

    private static Room room101;
    private static List<String> originalAmenities;
    private static Set<Permission> originalManagerPermissions;

    @BeforeAll
    static void setUp() throws Exception {
        Assumptions.assumeTrue(TestDb.available(), "No database credentials; skipping");
        TestDb.init();
        TestDb.signIn("admin", "Admin@123");
        room101 = AppServices.get().rooms.list(true).stream()
                .filter(r -> r.getRoomNumber().equals("101")).findFirst().orElseThrow();
        originalAmenities = List.copyOf(room101.getAmenities());
        originalManagerPermissions = AppServices.get().roleAdmin.granted(Role.MANAGER);
    }

    @BeforeEach
    void signInAsAdministrator() throws Exception {
        TestDb.signIn("admin", "Admin@123");
    }

    @AfterAll
    static void tearDown() throws Exception {
        if (TestDb.available()) {
            TestDb.signIn("admin", "Admin@123");
            try {
                AppServices.get().roleAdmin.save(Role.MANAGER, originalManagerPermissions);
                AppServices.get().rooms.update(room101.getId(), room101.getPricePerNight().toBigDecimal(),
                        room101.getCapacity(), room101.getBedConfiguration(), room101.getDescription(),
                        room101.isActive(), originalAmenities);
                Database.transact(c -> {
                    try (var ps = c.prepareStatement("DELETE FROM room_images WHERE file_path LIKE 'uploads/rooms/%'")) {
                        ps.executeUpdate();
                    }
                    return null;
                });
                Files.walk(Path.of("uploads", "rooms")).filter(Files::isRegularFile)
                        .forEach(p -> p.toFile().delete());
            } catch (Exception ignored) {
                // Cleanup is best effort; the test database is for demonstration.
            } finally {
                TestDb.cleanup();
                TestDb.signOut();
            }
        }
    }

    @Test
    void amenitiesAreSavedAndShownOnTheRoom() throws Exception {
        AppServices.get().rooms.update(room101.getId(), room101.getPricePerNight().toBigDecimal(),
                room101.getCapacity(), room101.getBedConfiguration(), room101.getDescription(), true,
                List.of("Wi-Fi", " Balcony ", "Wi-Fi", ""));
        Room reloaded = AppServices.get().rooms.list(true).stream()
                .filter(r -> r.getRoomNumber().equals("101")).findFirst().orElseThrow();
        assertEquals(List.of("Balcony", "Wi-Fi"), reloaded.getAmenities().stream().sorted().toList(),
                "blanks and duplicates are dropped, spaces trimmed");
    }

    @Test
    void photoIsCopiedIntoUploadsAndRecorded() throws Exception {
        Path source = Files.createTempFile("hms-photo", ".png");
        Files.write(source, new byte[]{(byte) 0x89, 'P', 'N', 'G', 1, 2, 3}, java.nio.file.StandardOpenOption.TRUNCATE_EXISTING);
        long roomId = AppServices.get().rooms.list(true).stream()
                .filter(r -> r.getRoomNumber().equals("201")).findFirst().orElseThrow().getId();
        Path stored = AppServices.get().rooms.addPhoto(roomId, source, "test photo");
        assertTrue(Files.exists(stored), "photo copied into uploads/rooms");
        assertTrue(AppServices.get().rooms.photos(roomId).stream().anyMatch(p -> p.equals(stored)));
        Files.deleteIfExists(source);
    }

    @Test
    void textFileIsRefusedAsPhoto() throws Exception {
        Path source = Files.createTempFile("hms-notes", ".txt");
        Files.writeString(source, "not a photo", StandardCharsets.UTF_8);
        long roomId = room101.getId();
        assertThrows(ValidationException.class, () -> AppServices.get().rooms.addPhoto(roomId, source, "x"));
        Files.deleteIfExists(source);
    }

    @Test
    void administratorCanChangeAManagersPermissionsAndTheChangeIsSaved() throws Exception {
        Set<Permission> changed = EnumSet.copyOf(originalManagerPermissions);
        changed.remove(Permission.SALARY_VIEW);
        changed.add(Permission.SALARY_VIEW);
        changed.remove(Permission.INVENTORY_MANAGE);
        AppServices.get().roleAdmin.save(Role.MANAGER, changed);
        assertEquals(changed, AppServices.get().roleAdmin.granted(Role.MANAGER));
    }

    @Test
    void administratorCannotRemoveOwnUserManagement() {
        assertThrows(ValidationException.class, () -> AppServices.get().roleAdmin.save(Role.ADMIN,
                EnumSet.of(Permission.DASHBOARD_VIEW)));
    }

    @Test
    void receptionistCannotChangePermissions() throws Exception {
        TestDb.signIn("reception", "Reception@123");
        try {
            assertThrows(AuthorizationException.class, () -> AppServices.get().roleAdmin.granted(Role.MANAGER));
        } finally {
            TestDb.signOut();
        }
    }
}
