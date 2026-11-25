package com.hotelmanagement.security;

import com.hotelmanagement.exception.HotelException;
import com.hotelmanagement.repository.Database;
import com.hotelmanagement.repository.UserRepository;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Replaces the placeholder hashes that 03_sample_data.sql inserts (NEEDS_HASH) with
 * BCrypt hashes of the demo passwords listed in database/README.md. Runs at start-up.
 * Demo accounts only. Real deployments should disable this and set passwords by hand.
 */
public final class DemoAccountSeeder {

    static final Map<String, String> DEMO_PASSWORDS = new LinkedHashMap<>();

    static {
        DEMO_PASSWORDS.put("admin", "Admin@123");
        DEMO_PASSWORDS.put("manager", "Manager@123");
        DEMO_PASSWORDS.put("reception", "Reception@123");
        DEMO_PASSWORDS.put("accounts", "Accounts@123");
        DEMO_PASSWORDS.put("housekeeping", "Housekeeping@123");
        DEMO_PASSWORDS.put("restaurant", "Restaurant@123");
    }

    private final PasswordHasher hasher;

    public DemoAccountSeeder(PasswordHasher hasher) {
        this.hasher = hasher;
    }

    /** Returns the number of accounts that were given a real hash. */
    public int seedIfNeeded() throws HotelException {
        return Database.transact(c -> {
            int updated = 0;
            UserRepository users = new UserRepository();
            for (Map.Entry<String, String> entry : DEMO_PASSWORDS.entrySet()) {
                var found = users.findByUsername(c, entry.getKey());
                if (found.isPresent() && "NEEDS_HASH".equals(found.get().getPasswordHash())) {
                    users.updatePasswordHash(c, found.get().getId(), hasher.hash(entry.getValue()));
                    updated++;
                }
            }
            return updated;
        });
    }
}
