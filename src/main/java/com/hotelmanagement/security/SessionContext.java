package com.hotelmanagement.security;

import java.util.Optional;

/**
 * Holds the one active session for this desktop app. Thread-safe, because
 * background tasks read the current user to write audit entries.
 */
public final class SessionContext {

    private static volatile Session current;

    private SessionContext() {
    }

    public static void start(Session session) {
        current = session;
    }

    public static void end() {
        current = null;
    }

    public static Optional<Session> current() {
        return Optional.ofNullable(current);
    }

    public static Session require() {
        Session s = current;
        if (s == null) {
            throw new IllegalStateException("No user is signed in");
        }
        return s;
    }
}
