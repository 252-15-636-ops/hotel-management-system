package com.hotelmanagement.report;

import com.hotelmanagement.model.value.Money;
import com.hotelmanagement.repository.ReportRepository;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * The seven report types from Phase 1 FR-12. Each one extends ReportGenerator and differs only in
 * what it reads and how it lays the rows out.
 */
public final class ReportLibrary {

    private ReportLibrary() {
    }

    public static ReportGenerator revenue() {
        return new RevenueReport();
    }

    public static ReportGenerator occupancy() {
        return new OccupancyReport();
    }

    public static ReportGenerator payments() {
        return new PaymentReport();
    }

    public static ReportGenerator bookings() {
        return new BookingReport();
    }

    public static ReportGenerator outstanding() {
        return new OutstandingReport();
    }

    public static ReportGenerator attendance() {
        return new AttendanceReport();
    }

    public static ReportGenerator inventory() {
        return new InventoryReport();
    }

    /** Revenue per day, with a grand total. */
    private static final class RevenueReport extends ReportGenerator {
        private record Data(List<ReportRepository.Point> days, Money total) implements ReportGenerator.Data {
        }

        @Override
        protected ReportGenerator.Data collect(Connection c, LocalDate from, LocalDate to) throws SQLException {
            ReportRepository repo = new ReportRepository();
            return new Data(repo.revenueByDay(c, from, to), repo.paymentTotal(c, from, to));
        }

        @Override
        protected ReportTable format(ReportGenerator.Data d, LocalDate from, LocalDate to) {
            Data data = (Data) d;
            List<List<String>> rows = new ArrayList<>();
            for (ReportRepository.Point p : data.days()) {
                rows.add(List.of(p.label(), p.money().format(), String.valueOf(p.count())));
            }
            return new ReportTable(title(), from + " to " + to, List.of("Date", "Revenue", "Payments"), rows,
                    "Total revenue: " + data.total().format());
        }

        @Override
        public String title() {
            return "Revenue report";
        }
    }

    /** Occupancy percentage per day. */
    private static final class OccupancyReport extends ReportGenerator {
        private record Data(List<ReportRepository.Point> days) implements ReportGenerator.Data {
        }

        @Override
        protected ReportGenerator.Data collect(Connection c, LocalDate from, LocalDate to) throws SQLException {
            return new Data(new ReportRepository().occupancy(c, from, to));
        }

        @Override
        protected ReportTable format(ReportGenerator.Data d, LocalDate from, LocalDate to) {
            List<List<String>> rows = new ArrayList<>();
            long sum = 0;
            for (ReportRepository.Point p : ((Data) d).days()) {
                rows.add(List.of(p.label(), p.count() + "%"));
                sum += p.count();
            }
            long average = rows.isEmpty() ? 0 : sum / rows.size();
            return new ReportTable(title(), from + " to " + to, List.of("Date", "Occupancy"), rows,
                    "Average occupancy: " + average + "%");
        }

        @Override
        public String title() {
            return "Room occupancy";
        }
    }

    /** Payments grouped by method. */
    private static final class PaymentReport extends ReportGenerator {
        private record Data(List<ReportRepository.Point> byMethod, Money total) implements ReportGenerator.Data {
        }

        @Override
        protected ReportGenerator.Data collect(Connection c, LocalDate from, LocalDate to) throws SQLException {
            ReportRepository repo = new ReportRepository();
            return new Data(repo.paymentsByMethod(c, from, to), repo.paymentTotal(c, from, to));
        }

        @Override
        protected ReportTable format(ReportGenerator.Data d, LocalDate from, LocalDate to) {
            Data data = (Data) d;
            List<List<String>> rows = new ArrayList<>();
            for (ReportRepository.Point p : data.byMethod()) {
                rows.add(List.of(p.label(), String.valueOf(p.count()), p.money().format()));
            }
            return new ReportTable(title(), from + " to " + to, List.of("Method", "Count", "Amount"), rows,
                    "Total collected: " + data.total().format());
        }

        @Override
        public String title() {
            return "Payments by method";
        }
    }

    /** Reservations by arrival date. */
    private static final class BookingReport extends ReportGenerator {
        private record Data(List<String> lines) implements ReportGenerator.Data {
        }

        @Override
        protected ReportGenerator.Data collect(Connection c, LocalDate from, LocalDate to) throws SQLException {
            return new Data(new ReportRepository().bookingHistory(c, from, to));
        }

        @Override
        protected ReportTable format(ReportGenerator.Data d, LocalDate from, LocalDate to) {
            List<List<String>> rows = new ArrayList<>();
            for (String line : ((Data) d).lines()) {
                rows.add(List.of(line.split(",", -1)));
            }
            return new ReportTable(title(), from + " to " + to,
                    List.of("Confirmation", "Guest", "Check-in", "Check-out", "Status"), rows,
                    rows.size() + " reservation(s)");
        }

        @Override
        public String title() {
            return "Booking history";
        }
    }

    /** Invoices with an unpaid balance. Date range does not apply. */
    private static final class OutstandingReport extends ReportGenerator {
        private record Data(List<String> lines) implements ReportGenerator.Data {
        }

        @Override
        protected ReportGenerator.Data collect(Connection c, LocalDate from, LocalDate to) throws SQLException {
            return new Data(new ReportRepository().outstanding(c));
        }

        @Override
        protected ReportTable format(ReportGenerator.Data d, LocalDate from, LocalDate to) {
            List<List<String>> rows = new ArrayList<>();
            for (String line : ((Data) d).lines()) {
                rows.add(List.of(line.split(",", -1)));
            }
            return new ReportTable(title(), "As of " + LocalDate.now(),
                    List.of("Invoice", "Guest", "Total", "Paid", "Balance", "Status"), rows,
                    rows.size() + " open invoice(s)");
        }

        @Override
        public String title() {
            return "Outstanding payments";
        }
    }

    /** Attendance counts by status for the period. */
    private static final class AttendanceReport extends ReportGenerator {
        private record Data(Map<String, Long> counts) implements ReportGenerator.Data {
        }

        @Override
        protected ReportGenerator.Data collect(Connection c, LocalDate from, LocalDate to) throws SQLException {
            return new Data(new ReportRepository().attendanceSummary(c, from, to));
        }

        @Override
        protected ReportTable format(ReportGenerator.Data d, LocalDate from, LocalDate to) {
            List<List<String>> rows = new ArrayList<>();
            long total = 0;
            for (Map.Entry<String, Long> e : ((Data) d).counts().entrySet()) {
                rows.add(List.of(e.getKey(), String.valueOf(e.getValue())));
                total += e.getValue();
            }
            return new ReportTable(title(), from + " to " + to, List.of("Status", "Days"), rows,
                    "Attendance records: " + total);
        }

        @Override
        public String title() {
            return "Staff attendance";
        }
    }

    /** Inventory items at or below reorder level. */
    private static final class InventoryReport extends ReportGenerator {
        private record Data(List<String> lines) implements ReportGenerator.Data {
        }

        @Override
        protected ReportGenerator.Data collect(Connection c, LocalDate from, LocalDate to) throws SQLException {
            return new Data(new ReportRepository().lowStock(c));
        }

        @Override
        protected ReportTable format(ReportGenerator.Data d, LocalDate from, LocalDate to) {
            List<List<String>> rows = new ArrayList<>();
            for (String line : ((Data) d).lines()) {
                rows.add(List.of(line.split(",", -1)));
            }
            return new ReportTable(title(), "As of " + LocalDate.now(),
                    List.of("SKU", "Item", "On hand", "Reorder level"), rows,
                    rows.size() + " item(s) at or below reorder level");
        }

        @Override
        public String title() {
            return "Low stock";
        }
    }
}
