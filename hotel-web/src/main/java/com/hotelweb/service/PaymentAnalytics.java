package com.hotelweb.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Money coming in: charts for the dashboards and the filtered payment list with its CSV export.
 *
 * Dates are hotel dates. The database connection runs in the hotel's UTC offset (see application.properties),
 * so the date values in these queries match the hotel's own calendar.
 * Every query uses fixed SQL text. User input only goes in as bound parameters.
 */
@Service
public class PaymentAnalytics {

    public static final List<String> METHODS = List.of("CASH", "CARD", "BANK_TRANSFER", "MOBILE_FINANCIAL");
    public static final List<String> STATUSES = List.of("COMPLETED", "FAILED");

    /** Filter for the payment list. Null fields mean "no limit". */
    public record Filter(LocalDate from, LocalDate to, String method, String status, String search) {}

    private final JdbcTemplate jdbc;
    private final ZoneId hotelZone;

    public PaymentAnalytics(JdbcTemplate jdbc, @Value("${hotel.timezone:Asia/Dhaka}") String zone) {
        this.jdbc = jdbc;
        this.hotelZone = ZoneId.of(zone);
    }

    public LocalDate today() {
        return LocalDate.now(hotelZone);
    }

    /** The default filter: the last 30 days, all methods and statuses. */
    public Filter defaultFilter(LocalDate from, LocalDate to, String method, String status, String search) {
        LocalDate end = to != null ? to : today();
        LocalDate start = from != null ? from : end.minusDays(29);
        if (start.isAfter(end)) {
            LocalDate swap = start;
            start = end;
            end = swap;
        }
        return new Filter(start, end, blankToNull(method), blankToNull(status), blankToNull(search));
    }

    // ---- dashboard charts ------------------------------------------------------------------

    /** All dashboard charts in one map: daily (30 days), monthly (12 months), by method and by status (30 days). */
    public Map<String, Object> dashboardCharts() {
        Filter last30 = defaultFilter(null, null, null, null, null);
        Map<String, Object> charts = new LinkedHashMap<>();
        charts.put("daily", dailySeries(last30));
        charts.put("monthly", monthlySeries(today(), 12));
        charts.put("methods", methodSeries(last30));
        charts.put("status", statusSeries(last30));
        return charts;
    }

    /** Completed payments per day, with zero for days without payments. */
    public Map<String, Object> dailySeries(Filter f) {
        Map<LocalDate, BigDecimal> byDay = new LinkedHashMap<>();
        for (LocalDate d = f.from(); !d.isAfter(f.to()); d = d.plusDays(1)) {
            byDay.put(d, BigDecimal.ZERO);
        }
        for (Map<String, Object> row : jdbc.queryForList("""
                SELECT DATE(p.paid_at) AS day, COALESCE(SUM(p.amount), 0) AS amount
                  FROM payments p
                 WHERE p.status = 'COMPLETED' AND p.paid_at >= ? AND p.paid_at < ?
                 GROUP BY DATE(p.paid_at)
                """, start(f.from()), end(f.to()))) {
            LocalDate day = ((java.sql.Date) row.get("day")).toLocalDate();
            byDay.put(day, (BigDecimal) row.get("amount"));
        }
        List<String> labels = new ArrayList<>();
        List<BigDecimal> values = new ArrayList<>();
        byDay.forEach((d, v) -> {
            labels.add(d.toString());
            values.add(v);
        });
        return series(labels, values);
    }

    /** Completed payments per month for the last {@code months} months, ending with the month of {@code endDate}. */
    public Map<String, Object> monthlySeries(LocalDate endDate, int months) {
        YearMonth last = YearMonth.from(endDate);
        Map<YearMonth, BigDecimal> byMonth = new LinkedHashMap<>();
        for (int i = months - 1; i >= 0; i--) {
            byMonth.put(last.minusMonths(i), BigDecimal.ZERO);
        }
        LocalDate first = last.minusMonths(months - 1L).atDay(1);
        for (Map<String, Object> row : jdbc.queryForList("""
                SELECT DATE_FORMAT(p.paid_at, '%Y-%m') AS ym, COALESCE(SUM(p.amount), 0) AS amount
                  FROM payments p
                 WHERE p.status = 'COMPLETED' AND p.paid_at >= ? AND p.paid_at < ?
                 GROUP BY DATE_FORMAT(p.paid_at, '%Y-%m')
                """, start(first), end(last.atEndOfMonth()))) {
            byMonth.put(YearMonth.parse((String) row.get("ym")), (BigDecimal) row.get("amount"));
        }
        List<String> labels = new ArrayList<>();
        List<BigDecimal> values = new ArrayList<>();
        byMonth.forEach((ym, v) -> {
            labels.add(ym.toString());
            values.add(v);
        });
        return series(labels, values);
    }

    /** Completed money by payment method, all four methods shown. */
    public Map<String, Object> methodSeries(Filter f) {
        Map<String, BigDecimal> byMethod = new LinkedHashMap<>();
        METHODS.forEach(m -> byMethod.put(m, BigDecimal.ZERO));
        for (Map<String, Object> row : jdbc.queryForList("""
                SELECT p.method, COALESCE(SUM(p.amount), 0) AS amount
                  FROM payments p
                 WHERE p.status = 'COMPLETED' AND p.paid_at >= ? AND p.paid_at < ?
                 GROUP BY p.method
                """, start(f.from()), end(f.to()))) {
            byMethod.put((String) row.get("method"), (BigDecimal) row.get("amount"));
        }
        return series(new ArrayList<>(byMethod.keySet()), new ArrayList<>(byMethod.values()));
    }

    /** Number of payments that completed and that failed. */
    public Map<String, Object> statusSeries(Filter f) {
        Map<String, BigDecimal> byStatus = new LinkedHashMap<>();
        STATUSES.forEach(s -> byStatus.put(s, BigDecimal.ZERO));
        for (Map<String, Object> row : jdbc.queryForList("""
                SELECT p.status, COUNT(*) AS n
                  FROM payments p
                 WHERE p.paid_at >= ? AND p.paid_at < ?
                 GROUP BY p.status
                """, start(f.from()), end(f.to()))) {
            byStatus.put((String) row.get("status"), BigDecimal.valueOf(((Number) row.get("n")).longValue()));
        }
        return series(new ArrayList<>(byStatus.keySet()), new ArrayList<>(byStatus.values()));
    }

    // ---- filtered payment list ------------------------------------------------------------------

    /** Totals for the filtered list: money, count and average of completed payments, and failed count. */
    public Map<String, Object> summary(Filter f) {
        Map<String, Object> row = jdbc.queryForMap("""
                SELECT COALESCE(SUM(CASE WHEN p.status = 'COMPLETED' THEN p.amount END), 0) AS total,
                       COALESCE(SUM(CASE WHEN p.status = 'COMPLETED' THEN 1 ELSE 0 END), 0) AS completed_count,
                       COALESCE(SUM(CASE WHEN p.status = 'FAILED' THEN 1 ELSE 0 END), 0) AS failed_count
                  FROM payments p
                  JOIN invoices i ON i.id = p.invoice_id
                  LEFT JOIN reservations r ON r.id = i.reservation_id
                  LEFT JOIN guests g ON g.id = i.guest_id OR g.id = r.guest_id
                """ + where(f), params(f, true).toArray());
        BigDecimal total = (BigDecimal) row.get("total");
        long count = ((Number) row.get("completed_count")).longValue();
        row.put("average", count == 0 ? BigDecimal.ZERO : total.divide(BigDecimal.valueOf(count), 2, java.math.RoundingMode.HALF_UP));
        return row;
    }

    /** Payment rows for the filtered list, newest first. */
    public List<Map<String, Object>> rows(Filter f, int limit) {
        List<Object> params = params(f, true);
        params.add(limit);
        return jdbc.queryForList("""
                SELECT p.id, p.paid_at, p.amount, p.method, p.reference, p.status, i.invoice_number,
                       r.confirmation_number, g.full_name AS guest
                  FROM payments p
                  JOIN invoices i ON i.id = p.invoice_id
                  LEFT JOIN reservations r ON r.id = i.reservation_id
                  LEFT JOIN guests g ON g.id = i.guest_id OR g.id = r.guest_id
                """ + where(f) + " ORDER BY p.paid_at DESC, p.id DESC LIMIT ?", params.toArray());
    }

    // ---- helpers ------------------------------------------------------------------------------

    private static String where(Filter f) {
        StringBuilder sql = new StringBuilder(" WHERE p.paid_at >= ? AND p.paid_at < ?");
        if (f.method() != null) {
            sql.append(" AND p.method = ?");
        }
        if (f.status() != null) {
            sql.append(" AND p.status = ?");
        }
        if (f.search() != null) {
            sql.append(" AND (i.invoice_number LIKE ? OR r.confirmation_number LIKE ? OR g.full_name LIKE ?)");
        }
        return sql.toString();
    }

    private static List<Object> params(Filter f, boolean withSearch) {
        List<Object> params = new ArrayList<>();
        params.add(start(f.from()));
        params.add(end(f.to()));
        if (f.method() != null) {
            params.add(f.method());
        }
        if (f.status() != null) {
            params.add(f.status());
        }
        if (withSearch && f.search() != null) {
            String like = "%" + f.search() + "%";
            params.add(like);
            params.add(like);
            params.add(like);
        }
        return params;
    }

    private static LocalDateTime start(LocalDate d) {
        return d.atStartOfDay();
    }

    /** Exclusive end: the day after {@code d}. */
    private static LocalDateTime end(LocalDate d) {
        return d.plusDays(1).atStartOfDay();
    }

    private static Map<String, Object> series(List<String> labels, List<?> values) {
        Map<String, Object> s = new LinkedHashMap<>();
        s.put("labels", labels);
        s.put("values", values);
        return s;
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
