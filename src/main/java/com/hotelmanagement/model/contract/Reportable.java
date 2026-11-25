package com.hotelmanagement.model.contract;

/** Something that can appear in a report with a title and printable lines. */
public interface Reportable {

    String reportTitle();

    /** One printable line per row, comma-free text for CSV or PDF. */
    java.util.List<String> reportLines();
}
