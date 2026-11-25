package com.hotelmanagement.security;

import com.hotelmanagement.exception.ValidationException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class PasswordHasherTest {

    private final PasswordHasher hasher = new PasswordHasher();

    @Test
    void hashIsBCryptAndNeverEqualsPlainText() throws Exception {
        String hash = hasher.hash("Reception@123");
        assertTrue(hash.startsWith("$2"));
        assertNotEquals("Reception@123", hash);
    }

    @Test
    void correctPasswordMatchesAndWrongOneDoesNot() throws Exception {
        String hash = hasher.hash("Reception@123");
        assertTrue(hasher.matches("Reception@123", hash));
        assertFalse(hasher.matches("reception@123", hash));
    }

    @Test
    void samepasswordGetsDifferentSalts() throws Exception {
        assertNotEquals(hasher.hash("Manager@123"), hasher.hash("Manager@123"));
    }

    @Test
    void policyRejectsShortAndLetterOnlyPasswords() {
        assertThrows(ValidationException.class, () -> PasswordPolicy.check("abc1"));
        assertThrows(ValidationException.class, () -> PasswordPolicy.check("onlyletters"));
        assertThrows(ValidationException.class, () -> PasswordPolicy.check("12345678"));
    }

    @Test
    void placeholderHashNeverMatches() {
        assertFalse(hasher.matches("anything", "NEEDS_HASH"));
    }
}
