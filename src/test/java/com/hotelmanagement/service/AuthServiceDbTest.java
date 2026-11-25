package com.hotelmanagement.service;

import com.hotelmanagement.exception.AuthenticationException;
import com.hotelmanagement.exception.AuthorizationException;
import com.hotelmanagement.model.Role;
import com.hotelmanagement.security.SessionContext;
import com.hotelmanagement.support.TestDb;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.TestMethodOrder;
import org.junit.jupiter.api.MethodOrderer;
import org.junit.jupiter.api.Order;

import static org.junit.jupiter.api.Assertions.*;

/** Sign-in, lockout, and role-based access against the real database (FR-01, NFR-06, NFR-07). */
@TestMethodOrder(MethodOrderer.OrderAnnotation.class)
class AuthServiceDbTest {

    @BeforeAll
    static void setUp() throws Exception {
        Assumptions.assumeTrue(TestDb.available(), "No database credentials; skipping");
        TestDb.init();
    }

    @AfterAll
    static void tearDown() throws Exception {
        if (TestDb.available()) {
            TestDb.signIn("admin", "Admin@123");
            try {
                TestDb.cleanup();
            } finally {
                TestDb.signOut();
            }
        }
    }

    @Test
    @Order(1)
    void demoReceptionistSignsInWithCorrectPassword() throws Exception {
        var session = AppServices.get().authService.login("reception", "Reception@123");
        assertEquals(Role.RECEPTIONIST, session.getUser().getRole());
        assertTrue(session.getUser().hasPermission(com.hotelmanagement.model.Permission.RESERVATION_MANAGE));
        assertFalse(session.getUser().hasPermission(com.hotelmanagement.model.Permission.REFUND_MANAGE),
                "Receptionists must not refund (Phase 1, section 7)");
        TestDb.signOut();
    }

    @Test
    @Order(2)
    void wrongPasswordIsRefusedWithGenericMessage() {
        AuthenticationException e = assertThrows(AuthenticationException.class,
                () -> AppServices.get().authService.login("reception", "wrong-password-1"));
        assertEquals("Invalid username or password", e.userMessage());
        assertTrue(SessionContext.current().isEmpty());
    }

    @Test
    @Order(3)
    void unknownUserGetsTheSameMessageAsWrongPassword() {
        AuthenticationException e = assertThrows(AuthenticationException.class,
                () -> AppServices.get().authService.login("nobody-here", "whatever1"));
        assertEquals("Invalid username or password", e.userMessage(),
                "Messages must not reveal whether a username exists");
    }

    @Test
    @Order(4)
    void accountLocksAfterFiveFailuresAndCorrectPasswordIsStillRefused() throws Exception {
        TestDb.signIn("admin", "Admin@123");
        boolean exists = AppServices.get().users.list().stream().anyMatch(u -> u.getUsername().equals("test_lock"));
        if (!exists) {
            AppServices.get().users.create("test_lock", "Lock Test", null, Role.RECEPTIONIST, "Locked@123");
        }
        var lockUser = AppServices.get().users.list().stream()
                .filter(u -> u.getUsername().equals("test_lock")).findFirst().orElseThrow();
        AppServices.get().users.resetPassword(lockUser, "Locked@123");
        AppServices.get().users.unlock(lockUser);
        TestDb.signOut();

        for (int i = 0; i < 5; i++) {
            assertThrows(AuthenticationException.class,
                    () -> AppServices.get().authService.login("test_lock", "wrong-password-9"));
        }
        AuthenticationException locked = assertThrows(AuthenticationException.class,
                () -> AppServices.get().authService.login("test_lock", "Locked@123"));
        assertTrue(locked.userMessage().startsWith("Account is locked"), locked.userMessage());
    }

    @Test
    @Order(5)
    void administratorCanUnlockAndUserCanSignInAgain() throws Exception {
        TestDb.signIn("admin", "Admin@123");
        var user = AppServices.get().users.list().stream()
                .filter(u -> u.getUsername().equals("test_lock")).findFirst().orElseThrow();
        AppServices.get().users.unlock(user);
        TestDb.signOut();

        var session = AppServices.get().authService.login("test_lock", "Locked@123");
        assertEquals("test_lock", session.getUser().getUsername());
        TestDb.signOut();
    }

    @Test
    @Order(6)
    void receptionistCannotOpenAdministration() throws Exception {
        TestDb.signIn("reception", "Reception@123");
        assertThrows(AuthorizationException.class, () -> AppServices.get().users.list());
        assertThrows(AuthorizationException.class, () -> AppServices.get().audit.recent(10));
        TestDb.signOut();
    }

    @Test
    @Order(7)
    void salaryIsHiddenFromManagerButVisibleToAdministrator() throws Exception {
        // Phase 1 section 7: salary is restricted. The manager manages staff but does not see pay.
        TestDb.signIn("manager", "Manager@123");
        assertTrue(AppServices.get().staff.employees().stream().allMatch(e -> e.salary() == null),
                "Manager must not see salaries");
        TestDb.signOut();

        TestDb.signIn("admin", "Admin@123");
        assertTrue(AppServices.get().staff.employees().stream().allMatch(e -> e.salary() != null),
                "Administrator sees salaries");
        TestDb.signOut();

        TestDb.signIn("housekeeping", "Housekeeping@123");
        assertThrows(AuthorizationException.class, () -> AppServices.get().staff.employees());
        TestDb.signOut();
    }

    @Test
    @Order(8)
    void sampleDataDemoPasswordsAreNoLongerPlaceholders() throws Exception {
        TestDb.signIn("accounts", "Accounts@123");
        assertEquals("accounts", SessionContext.require().getUser().getUsername());
        TestDb.signOut();
    }
}
