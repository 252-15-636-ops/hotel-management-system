package com.hotelmanagement.model.value;

import com.hotelmanagement.exception.ValidationException;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * Half-open date interval [start, end): a stay from 10 to 12 March covers the
 * nights of 10 and 11 March. Check-out day does not conflict with arrival day.
 */
public final class DateRange {

    private final LocalDate start;
    private final LocalDate end;

    public DateRange(LocalDate start, LocalDate end) throws ValidationException {
        if (start == null || end == null) {
            throw new ValidationException("Check-in and check-out dates are required");
        }
        if (!end.isAfter(start)) {
            throw new ValidationException("Check-out date must be after check-in date");
        }
        this.start = start;
        this.end = end;
    }

    public LocalDate getStart() {
        return start;
    }

    public LocalDate getEnd() {
        return end;
    }

    /** Number of nights, which is the number of room-nights this range holds. */
    public long nights() {
        return ChronoUnit.DAYS.between(start, end);
    }

    public boolean overlaps(DateRange other) {
        return start.isBefore(other.end) && end.isAfter(other.start);
    }

    public boolean contains(LocalDate date) {
        return !date.isBefore(start) && date.isBefore(end);
    }

    @Override
    public String toString() {
        return start + " to " + end;
    }
}
