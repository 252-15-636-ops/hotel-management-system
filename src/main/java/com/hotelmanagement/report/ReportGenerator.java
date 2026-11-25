package com.hotelmanagement.report;

import com.hotelmanagement.exception.HotelException;
import com.hotelmanagement.repository.Database;

import java.sql.Connection;
import java.sql.SQLException;
import java.time.LocalDate;

/**
 * Template method for reports (Phase 1, section 10.5; ADR-0006). The pipeline is fixed:
 * open a read connection, collect the data, format it into a table. Subclasses supply
 * only the collect and format steps, so every report follows the same flow.
 */
public abstract class ReportGenerator {

    /** Intermediate data passed from collect() to format(). Each report defines its own shape. */
    protected interface Data {
    }

    /** The public entry point. Final so the pipeline cannot be changed by a subclass. */
    public final ReportTable generate(LocalDate from, LocalDate to) throws HotelException {
        if (to.isBefore(from)) {
            throw new com.hotelmanagement.exception.ValidationException("The end date cannot be before the start date");
        }
        return Database.read(c -> format(collect(c, from, to), from, to));
    }

    /** Reads the figures for the period. Runs on a background thread. */
    protected abstract Data collect(Connection c, LocalDate from, LocalDate to) throws SQLException;

    /** Turns the figures into a printable table. */
    protected abstract ReportTable format(Data data, LocalDate from, LocalDate to);

    /** Human title used in the screen, CSV file name and PDF heading. */
    public abstract String title();
}
