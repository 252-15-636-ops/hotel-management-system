package com.hotelmanagement.service;

import com.hotelmanagement.exception.RoomNotAvailableException;
import com.hotelmanagement.model.operations.Guest;
import com.hotelmanagement.model.room.Room;
import com.hotelmanagement.model.value.DateRange;
import com.hotelmanagement.repository.Database;
import com.hotelmanagement.service.ReservationService.BookingRequest;
import com.hotelmanagement.model.operations.Reservation;
import com.hotelmanagement.support.TestDb;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Concurrent reservation test (Phase 1, NFR-05; ADR-0002). Many threads book the same room for
 * the same nights at the same moment. Exactly one must succeed, and the database must hold one
 * stay for those nights.
 */
class BookingConcurrencyDbTest {

    private static final int THREADS = 20;
    private static final int ROUNDS = 3;

    /** Results kept for the performance report. */
    static final List<String> RESULTS = new ArrayList<>();

    private static long guestId;

    @BeforeAll
    static void setUp() throws Exception {
        Assumptions.assumeTrue(TestDb.available(), "No database credentials; skipping");
        TestDb.init();
        TestDb.signIn("reception", "Reception@123");
        guestId = AppServices.get().guests.register("TEST Concurrent Guest", "+8801700000099", null, null, null,
                Guest.IdType.NID, "TEST-CONC-" + System.nanoTime()).getId();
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
    void exactlyOneOfManySimultaneousBookingsWins() throws Exception {
        String[] rooms = {"101", "102", "103"};
        for (int round = 0; round < ROUNDS; round++) {
            LocalDate start = LocalDate.of(2031, 3 + round, 10);
            DateRange stay = new DateRange(start, start.plusDays(2));
            long roomId = roomId(rooms[round]);

            ExecutorService pool = Executors.newFixedThreadPool(THREADS);
            CountDownLatch gate = new CountDownLatch(1);
            AtomicInteger won = new AtomicInteger();
            AtomicInteger refused = new AtomicInteger();
            AtomicInteger other = new AtomicInteger();
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < THREADS; i++) {
                futures.add(pool.submit(() -> {
                    gate.await();
                    try {
                        AppServices.get().reservations.book(new BookingRequest(guestId, stay, List.of(roomId),
                                2, 0, Reservation.DiscountType.NONE, java.math.BigDecimal.ZERO, null));
                        won.incrementAndGet();
                    } catch (RoomNotAvailableException e) {
                        refused.incrementAndGet();
                    } catch (Exception e) {
                        other.incrementAndGet();
                    }
                    return null;
                }));
            }
            long started = System.nanoTime();
            gate.countDown();
            for (Future<?> f : futures) {
                f.get(60, TimeUnit.SECONDS);
            }
            long elapsedMs = (System.nanoTime() - started) / 1_000_000;
            pool.shutdown();

            assertEquals(1, won.get(), "Round " + round + ": exactly one booking must succeed");
            assertEquals(THREADS - 1, refused.get(), "Round " + round + ": every other booking must be refused");
            assertEquals(0, other.get(), "Round " + round + ": no unexpected errors");
            assertEquals(2, heldNights(roomId, stay), "Round " + round + ": one stay of two nights in the database");

            RESULTS.add(String.format("Round %d: %d simultaneous bookings for room %s -> %d success, %d refused, %d errors, %d ms",
                    round + 1, THREADS, rooms[round], won.get(), refused.get(), other.get(), elapsedMs));
        }
    }

    @Test
    void sequentialOverlapIsRefusedButTurnoverIsAllowed() throws Exception {
        LocalDate start = LocalDate.of(2031, 9, 1);
        long roomId = roomId("201");
        AppServices.get().reservations.book(new BookingRequest(guestId, new DateRange(start, start.plusDays(3)),
                List.of(roomId), 1, 0, Reservation.DiscountType.NONE, java.math.BigDecimal.ZERO, null));

        assertThrows(RoomNotAvailableException.class, () -> AppServices.get().reservations.book(new BookingRequest(
                guestId, new DateRange(start.plusDays(2), start.plusDays(5)), List.of(roomId), 1, 0,
                Reservation.DiscountType.NONE, java.math.BigDecimal.ZERO, null)));

        AppServices.get().reservations.book(new BookingRequest(guestId, new DateRange(start.plusDays(3), start.plusDays(5)),
                List.of(roomId), 1, 0, Reservation.DiscountType.NONE, java.math.BigDecimal.ZERO, null));
        assertEquals(5, heldNights(roomId, new DateRange(start, start.plusDays(5))));
    }

    private static long roomId(String number) throws Exception {
        return AppServices.get().rooms.list(true).stream()
                .filter(r -> r.getRoomNumber().equals(number)).findFirst()
                .map(Room::getId).orElseThrow();
    }

    private static int heldNights(long roomId, DateRange range) throws Exception {
        return Database.read(c -> {
            try (var ps = c.prepareStatement("SELECT COUNT(*) FROM room_nights WHERE room_id = ? AND stay_date >= ? AND stay_date < ?")) {
                ps.setLong(1, roomId);
                ps.setDate(2, java.sql.Date.valueOf(range.getStart()));
                ps.setDate(3, java.sql.Date.valueOf(range.getEnd()));
                try (var rs = ps.executeQuery()) {
                    rs.next();
                    return rs.getInt(1);
                }
            }
        });
    }
}
