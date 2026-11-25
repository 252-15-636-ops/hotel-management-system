package com.hotelmanagement.security;

import com.hotelmanagement.exception.ValidationException;
import org.mindrot.jbcrypt.BCrypt;

/** BCrypt hashing (cost 12, NFR-06). Plain-text passwords are never stored or logged. */
public final class PasswordHasher {

    private static final int COST = 12;

    public String hash(String plainText) throws ValidationException {
        PasswordPolicy.check(plainText);
        return BCrypt.hashpw(plainText, BCrypt.gensalt(COST));
    }

    public boolean matches(String plainText, String storedHash) {
        if (plainText == null || storedHash == null || !storedHash.startsWith("$2")) {
            return false;
        }
        return BCrypt.checkpw(plainText, storedHash);
    }
}
