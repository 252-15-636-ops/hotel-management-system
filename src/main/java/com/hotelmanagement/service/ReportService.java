package com.hotelmanagement.service;

import com.hotelmanagement.exception.HotelException;
import com.hotelmanagement.model.Permission;
import com.hotelmanagement.report.ReportExporter;
import com.hotelmanagement.report.ReportGenerator;
import com.hotelmanagement.report.ReportLibrary;
import com.hotelmanagement.report.ReportTable;
import com.hotelmanagement.repository.Database;
import com.hotelmanagement.repository.ReportRepository;
import com.hotelmanagement.security.AuthorizationService;

import java.nio.file.Path;
import java.time.LocalDate;

/**
 * Dashboard figures, reports and exports (FR-02, FR-12). Financial reports need FINANCE_VIEW;
 * the others need REPORT_VIEW. Exports need REPORT_EXPORT.
 */
public final class ReportService {

    /** The report types offered on the reports screen. */
    public enum Kind {
        REVENUE("Revenue", true),
        OCCUPANCY("Room occupancy", false),
        PAYMENTS("Payments by method", true),
        BOOKINGS("Booking history", false),
        OUTSTANDING("Outstanding payments", true),
        ATTENDANCE("Staff attendance", false),
        INVENTORY("Low stock", false);

        private final String label;
        private final boolean financial;

        Kind(String label, boolean financial) {
            this.label = label;
            this.financial = financial;
        }

        public String label() {
            return label;
        }

        public boolean financial() {
            return financial;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    private final AuthorizationService auth;
    private final AuditService audit;
    private final ReportExporter exporter = new ReportExporter();

    public ReportService(AuthorizationService auth, AuditService audit) {
        this.auth = auth;
        this.audit = audit;
    }

    public ReportRepository.DashboardSnapshot dashboard() throws HotelException {
        auth.require(Permission.DASHBOARD_VIEW);
        return Database.read(c -> new ReportRepository().dashboard(c));
    }

    public ReportTable run(Kind kind, LocalDate from, LocalDate to) throws HotelException {
        auth.require(kind.financial() ? Permission.FINANCE_VIEW : Permission.REPORT_VIEW);
        ReportGenerator generator = generatorFor(kind);
        return generator.generate(from, to);
    }

    public void exportCsv(ReportTable table, Path file) throws HotelException {
        auth.require(Permission.REPORT_EXPORT);
        exporter.toCsv(table, file);
        logExport(table, "CSV");
    }

    public void exportPdf(ReportTable table, Path file, String hotelName) throws HotelException {
        auth.require(Permission.REPORT_EXPORT);
        exporter.toPdf(table, file, hotelName);
        logExport(table, "PDF");
    }

    private void logExport(ReportTable table, String format) throws HotelException {
        Database.transact(c -> {
            audit.record(c, "REPORT_EXPORTED", "REPORT", null, table.title() + " " + format);
            return null;
        });
    }

    private static ReportGenerator generatorFor(Kind kind) {
        return switch (kind) {
            case REVENUE -> ReportLibrary.revenue();
            case OCCUPANCY -> ReportLibrary.occupancy();
            case PAYMENTS -> ReportLibrary.payments();
            case BOOKINGS -> ReportLibrary.bookings();
            case OUTSTANDING -> ReportLibrary.outstanding();
            case ATTENDANCE -> ReportLibrary.attendance();
            case INVENTORY -> ReportLibrary.inventory();
        };
    }
}
