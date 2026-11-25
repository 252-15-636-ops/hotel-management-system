package com.hotelmanagement.report;

import java.util.List;

/** A report ready to show or export: a title, column headings, rows, and an optional total line. */
public record ReportTable(String title, String period, List<String> headers, List<List<String>> rows, String total) {

    public ReportTable {
        headers = List.copyOf(headers);
        rows = rows.stream().map(List::copyOf).toList();
    }
}
