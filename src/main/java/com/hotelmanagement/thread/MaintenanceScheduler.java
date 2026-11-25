package com.hotelmanagement.thread;

import com.hotelmanagement.exception.HotelException;
import com.hotelmanagement.repository.Database;
import com.hotelmanagement.repository.SystemRepository;
import com.hotelmanagement.service.AppServices;

import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Background checks that run while the app is open (Phase 1, section 8.6):
 *   - Confirmed bookings past their arrival date are marked NO_SHOW and their rooms released.
 *   - Cleaning tasks scheduled before today and still open raise a notification.
 * Results are posted to the UI through the callback, which must hop to the FX thread itself.
 */
public final class MaintenanceScheduler {

    private static final Logger LOG = Logger.getLogger(MaintenanceScheduler.class.getName());

    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(r -> {
        Thread t = new Thread(r, "hms-maintenance");
        t.setDaemon(true);
        return t;
    });

    /** Runs immediately, then every 15 minutes. */
    public void start(Consumer<String> onMessage) {
        scheduler.scheduleAtFixedRate(() -> runOnce(onMessage), 0, 15, TimeUnit.MINUTES);
    }

    public void stop() {
        scheduler.shutdownNow();
    }

    void runOnce(Consumer<String> onMessage) {
        try {
            int noShows = AppServices.get().reservations.markOverdueNoShows();
            int overdueTasks = Database.read(c -> countOverdueTasks(c));
            if (noShows > 0) {
                onMessage.accept(noShows + " booking(s) marked as no-show and their rooms released");
            }
            if (overdueTasks > 0) {
                Database.transact(c -> {
                    new SystemRepository().notify(c, null, "Overdue housekeeping",
                            overdueTasks + " cleaning task(s) from earlier days are still open");
                    return null;
                });
                onMessage.accept(overdueTasks + " overdue housekeeping task(s)");
            }
        } catch (HotelException e) {
            LOG.log(Level.WARNING, "Maintenance check failed: " + e.getMessage(), e);
        }
    }

    private static int countOverdueTasks(java.sql.Connection c) throws java.sql.SQLException {
        try (var ps = c.prepareStatement(
                "SELECT COUNT(*) FROM housekeeping_tasks WHERE status IN ('PENDING','IN_PROGRESS') AND scheduled_date < CURDATE()");
             var rs = ps.executeQuery()) {
            rs.next();
            return rs.getInt(1);
        }
    }
}
