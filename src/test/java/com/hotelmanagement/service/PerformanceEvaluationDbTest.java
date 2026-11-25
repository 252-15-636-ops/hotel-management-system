package com.hotelmanagement.service;

import com.hotelmanagement.model.billing.Invoice;
import com.hotelmanagement.model.billing.InvoiceItem;
import com.hotelmanagement.model.billing.PaymentMethod;
import com.hotelmanagement.model.operations.Guest;
import com.hotelmanagement.model.operations.Reservation;
import com.hotelmanagement.model.room.RoomCategory;
import com.hotelmanagement.model.value.DateRange;
import com.hotelmanagement.model.value.Money;
import com.hotelmanagement.repository.BillingRepository;
import com.hotelmanagement.repository.Database;
import com.hotelmanagement.service.ReservationService.BookingRequest;
import com.hotelmanagement.support.TestDb;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Performance evaluation (Phase 1, section 13). Measures the five operations named in the brief and
 * writes the results to target/performance-results.md. Numbers depend on the machine; the report
 * records the environment alongside them.
 */
class PerformanceEvaluationDbTest {

    private static final List<String> LINES = new ArrayList<>();
    private static long guestId;

    @BeforeAll
    static void setUp() throws Exception {
        Assumptions.assumeTrue(TestDb.available(), "No database credentials; skipping");
        TestDb.init();
        TestDb.signIn("reception", "Reception@123");
        guestId = AppServices.get().guests.register("TEST Perf Guest", "+8801700000088", null, null, null,
                Guest.IdType.NID, "TEST-PERF-" + System.nanoTime()).getId();
    }

    @AfterAll
    static void tearDown() throws Exception {
        if (TestDb.available()) {
            Path out = Path.of("target", "performance-results.md");
            Files.createDirectories(out.getParent());
            String report = "# Performance results (" + LocalDate.now() + ")\n\n"
                    + "Environment: Windows 11, JDK 21.0.13, MySQL 8.4.0 (localhost), HikariCP pool of 8.\n\n"
                    + String.join("\n", LINES) + "\n";
            Files.writeString(out, report, StandardCharsets.UTF_8);
            System.out.println(report);
            TestDb.signIn("admin", "Admin@123");
            try {
                TestDb.cleanup();
            } finally {
                TestDb.signOut();
            }
        }
    }

    @Test
    void roomSearchLatency() throws Exception {
        DateRange stay = new DateRange(LocalDate.of(2033, 1, 10), LocalDate.of(2033, 1, 12));
        for (int i = 0; i < 5; i++) {
            AppServices.get().rooms.searchAvailable(stay, null, 2);       // warm-up
        }
        double[] ms = timeRuns(100, () -> AppServices.get().rooms.searchAvailable(stay, RoomCategory.DELUXE, 2));
        record("Room search (100 runs, free rooms for a 2-night stay)", ms);
    }

    @Test
    void reservationCreationLatency() throws Exception {
        long[] roomIds = AppServices.get().rooms.list(false).stream().limit(10).mapToLong(r -> r.getId()).toArray();
        LocalDate base = LocalDate.of(2032, 1, 1);
        int[] counter = {0};
        double[] ms = timeRuns(40, () -> {
            int i = counter[0]++;
            LocalDate start = base.plusDays(i);
            AppServices.get().reservations.book(new BookingRequest(guestId, new DateRange(start, start.plusDays(1)),
                    List.of(roomIds[i % roomIds.length]), 1, 0, Reservation.DiscountType.NONE, BigDecimal.ZERO, null));
            return null;
        });
        record("Reservation creation, locked and written in one transaction (40 runs)", ms);
    }

    @Test
    void bookingConflictPreventionUnderLoad() throws Exception {
        int threads = 50;
        int rounds = 3;
        for (int round = 0; round < rounds; round++) {
            LocalDate start = LocalDate.of(2033, 5 + round, 1);
            DateRange stay = new DateRange(start, start.plusDays(2));
            long roomId = AppServices.get().rooms.list(false).get(round + 5).getId();
            ExecutorService pool = Executors.newFixedThreadPool(threads);
            CountDownLatch gate = new CountDownLatch(1);
            AtomicInteger won = new AtomicInteger();
            AtomicInteger refused = new AtomicInteger();
            List<Future<?>> futures = new ArrayList<>();
            for (int i = 0; i < threads; i++) {
                futures.add(pool.submit(() -> {
                    gate.await();
                    try {
                        AppServices.get().reservations.book(new BookingRequest(guestId, stay, List.of(roomId), 1, 0,
                                Reservation.DiscountType.NONE, BigDecimal.ZERO, null));
                        won.incrementAndGet();
                    } catch (com.hotelmanagement.exception.RoomNotAvailableException e) {
                        refused.incrementAndGet();
                    }
                    return null;
                }));
            }
            long t0 = System.nanoTime();
            gate.countDown();
            for (Future<?> f : futures) {
                f.get(60, TimeUnit.SECONDS);
            }
            long ms = (System.nanoTime() - t0) / 1_000_000;
            pool.shutdown();
            assertEquals(1, won.get());
            LINES.add(String.format("- Conflict round %d: %d simultaneous bookings, %d accepted, %d refused, all resolved in %d ms",
                    round + 1, threads, won.get(), refused.get(), ms));
        }
        LINES.add("");
    }

    @Test
    void paymentProcessingLatency() throws Exception {
        Invoice inv = Database.transact(c -> {
            BillingRepository repo = new BillingRepository();
            Invoice i = new Invoice("TMP", null, null, BigDecimal.ZERO);
            repo.insertInvoice(c, i, 1L);
            InvoiceItem item = new InvoiceItem(InvoiceItem.Type.SERVICE, "Performance test charge", 1,
                    Money.of(20000), null, null);
            i.addItem(item);
            repo.insertItem(c, i.getId(), item);
            repo.saveTotals(c, i);
            return i;
        });
        int runs = 200;
        double[] ms = timeRuns(runs, () -> AppServices.get().billing.recordPayment(inv.getId(), PaymentMethod.CASH,
                new BigDecimal("100"), null));
        Invoice after = AppServices.get().billing.detail(inv.getId()).invoice();
        assertEquals(new BigDecimal("0.00"), after.balanceDue().toBigDecimal(), "200 x 100 settles 20000 exactly");
        record("Payment processing, validated and posted in one transaction (200 runs)", ms);
    }

    @Test
    void dashboardLoadingTime() throws Exception {
        for (int i = 0; i < 3; i++) {
            AppServices.get().reports.dashboard();
        }
        double[] ms = timeRuns(20, () -> AppServices.get().reports.dashboard());
        record("Dashboard load: 9 KPIs, 2 charts, 2 lists, one query set (20 warm runs)", ms);
    }

    private static double[] timeRuns(int runs, Callable_ work) throws Exception {
        double[] ms = new double[runs];
        for (int i = 0; i < runs; i++) {
            long t0 = System.nanoTime();
            work.run();
            ms[i] = (System.nanoTime() - t0) / 1_000_000.0;
        }
        return ms;
    }

    private static void record(String label, double[] ms) {
        double[] sorted = Arrays.copyOf(ms, ms.length);
        Arrays.sort(sorted);
        double mean = Arrays.stream(ms).average().orElse(0);
        double p95 = sorted[(int) Math.min(sorted.length - 1, Math.ceil(sorted.length * 0.95) - 1)];
        LINES.add(String.format("- %s: mean %.1f ms, p95 %.1f ms, max %.1f ms",
                label, mean, p95, sorted[sorted.length - 1]));
    }

    @FunctionalInterface
    private interface Callable_ {
        Object run() throws Exception;
    }
}
