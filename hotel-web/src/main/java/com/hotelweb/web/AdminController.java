package com.hotelweb.web;

import com.hotelweb.service.AdminService;
import com.hotelweb.service.CustomerService.BookingException;
import com.hotelweb.service.PaymentAnalytics;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.ModelAttribute;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/** Administrator panel: dashboard, rooms, reservations, users, payments, hotel information, room types, account. */
@Controller
public class AdminController {

    private final AdminService admin;
    private final PaymentAnalytics analytics;

    public AdminController(AdminService admin, PaymentAnalytics analytics) {
        this.admin = admin;
        this.analytics = analytics;
    }

    /** The signed-in person's full name, shown in the sidebar. */
    @ModelAttribute("userName")
    public String userName(@AuthenticationPrincipal UserDetails me) {
        return admin.fullNameFor(me.getUsername());
    }

    /** The signed-in person's role name (from the roles table), shown in the sidebar. */
    @ModelAttribute("roleLabel")
    public String roleLabel(@AuthenticationPrincipal UserDetails me) {
        return admin.roleNameFor(me.getUsername());
    }

    /** The role code (roles.code) of the signed-in user, from the ROLE_ authority. */
    static String roleCode(UserDetails me) {
        return me.getAuthorities().stream()
                .map(a -> a.getAuthority())
                .filter(a -> a.startsWith("ROLE_"))
                .map(a -> a.substring("ROLE_".length()))
                .findFirst()
                .orElse("");
    }

    /**
     * One dashboard per role. The four built-in roles have their own pages. Any other role gets the
     * generic dashboard, which only shows the cards its permissions allow.
     */
    @GetMapping("/admin")
    public String dashboard(@AuthenticationPrincipal UserDetails me, Model model) {
        switch (roleCode(me)) {
            case "MANAGER" -> {
                model.addAllAttributes(admin.managerDashboard());
                model.addAttribute("charts", analytics.dashboardCharts());
                return "admin/dashboard-manager";
            }
            case "RECEPTIONIST" -> {
                model.addAllAttributes(admin.receptionDashboard());
                return "admin/dashboard-reception";
            }
            case "ACCOUNTANT" -> {
                model.addAllAttributes(admin.accountantDashboard());
                model.addAttribute("charts", analytics.dashboardCharts());
                return "admin/dashboard-accountant";
            }
            case "ADMIN" -> {
                model.addAttribute("d", admin.dashboard());
                model.addAttribute("recent", admin.reservations(null).stream().limit(8).toList());
                model.addAttribute("charts", analytics.dashboardCharts());
                return "admin/dashboard";
            }
            default -> {
                model.addAllAttributes(admin.genericDashboard());
                model.addAttribute("charts", analytics.dashboardCharts());
                return "admin/dashboard-generic";
            }
        }
    }

    // ---- rooms --------------------------------------------------------------------------

    /** Room list with search, filters and a table or card view. */
    @GetMapping("/admin/rooms")
    public String rooms(@RequestParam(required = false) String q, @RequestParam(required = false) String status,
                        @RequestParam(required = false) String type, @RequestParam(required = false) Integer floor,
                        @RequestParam(required = false, defaultValue = "table") String view,
                        @RequestParam(required = false) String page, Model model) {
        Page<Map<String, Object>> pg = Page.of(admin.rooms(q, blankToNull(status), blankToNull(type), floor), page);
        model.addAttribute("rooms", pg.getItems());
        model.addAttribute("pg", pg);
        model.addAttribute("q", q);
        model.addAttribute("status", blankToNull(status));
        model.addAttribute("type", blankToNull(type));
        model.addAttribute("floor", floor);
        model.addAttribute("view", "cards".equals(view) ? "cards" : "table");
        model.addAttribute("statuses", List.of("AVAILABLE", "RESERVED", "OCCUPIED", "CLEANING", "MAINTENANCE"));
        model.addAttribute("types", admin.roomTypes());
        return "admin/rooms";
    }

    /** Read-only room details: calendar, current guest, upcoming bookings, history and housekeeping. */
    @GetMapping("/admin/rooms/{id:[0-9]+}")
    public String roomDetail(@PathVariable long id, Model model) {
        LocalDate today = analytics.today();
        model.addAttribute("room", admin.roomDetail(id));
        model.addAttribute("calendar", admin.roomCalendar(id, today, 60));
        model.addAttribute("guest", admin.currentGuest(id));
        model.addAttribute("upcoming", admin.upcomingBookings(id));
        model.addAttribute("history", admin.roomHistory(id));
        model.addAttribute("housekeeping", admin.housekeeping(id));
        model.addAttribute("maintenance", admin.openMaintenance(id));
        return "admin/room-detail";
    }

    private static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }

    @GetMapping("/admin/rooms/new")
    public String newRoom(Model model) {
        model.addAttribute("types", admin.roomTypes());
        return "admin/room-form";
    }

    @PostMapping("/admin/rooms/new")
    public String addRoom(@RequestParam String roomNumber, @RequestParam String typeCode, @RequestParam int floor,
                          @RequestParam int capacity, @RequestParam BigDecimal price,
                          @RequestParam(required = false) String bed, @RequestParam(required = false) String description,
                          RedirectAttributes flash) {
        try {
            admin.addRoom(roomNumber.trim(), typeCode, floor, capacity, price, bed, description);
            flash.addFlashAttribute("ok", "Room " + roomNumber + " added.");
            return "redirect:/admin/rooms";
        } catch (BookingException e) {
            flash.addFlashAttribute("error", e.getMessage());
            return "redirect:/admin/rooms/new";
        }
    }

    @GetMapping("/admin/rooms/{id}/edit")
    public String editRoom(@PathVariable long id, Model model) {
        model.addAttribute("room", admin.room(id));
        return "admin/room-edit";
    }

    @PostMapping("/admin/rooms/{id}/edit")
    public String updateRoom(@PathVariable long id, @RequestParam int capacity, @RequestParam BigDecimal price,
                             @RequestParam(required = false) String bed, @RequestParam(required = false) String description,
                             RedirectAttributes flash) {
        try {
            admin.updateRoom(id, capacity, price, bed, description);
            flash.addFlashAttribute("ok", "Room updated.");
        } catch (BookingException e) {
            flash.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/admin/rooms/" + id + "/edit";
    }

    @PostMapping("/admin/rooms/{id}/availability")
    public String availability(@PathVariable long id, @RequestParam String status, RedirectAttributes flash) {
        try {
            admin.setRoomAvailability(id, status);
            flash.addFlashAttribute("ok", "Room availability changed to " + status.toLowerCase() + ".");
        } catch (BookingException e) {
            flash.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/admin/rooms";
    }

    @PostMapping("/admin/rooms/{id}/delete")
    public String deleteRoom(@PathVariable long id, RedirectAttributes flash) {
        try {
            admin.deleteRoom(id);
            flash.addFlashAttribute("ok", "Room removed from the list.");
        } catch (BookingException e) {
            flash.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/admin/rooms";
    }

    // ---- reservations ---------------------------------------------------------------------

    @GetMapping("/admin/reservations")
    public String reservations(@RequestParam(required = false) String status,
                               @RequestParam(required = false) String page, Model model) {
        var all = admin.reservations(blankToNull(status));
        Page<Map<String, Object>> pg = Page.of(all, page);
        model.addAttribute("reservations", pg.getItems());
        model.addAttribute("pg", pg);
        model.addAttribute("status", blankToNull(status));
        model.addAttribute("statuses", List.of("PENDING", "CONFIRMED", "CHECKED_IN", "CHECKED_OUT", "CANCELLED", "NO_SHOW"));
        return "admin/reservations";
    }

    /** CSV export of the reservations with the same status filter (up to 10,000 rows). */
    @GetMapping("/admin/reservations/export.csv")
    public ResponseEntity<String> exportReservations(@RequestParam(required = false) String status) {
        StringBuilder csv = new StringBuilder("﻿");
        csv.append("Confirmation,Guest,Rooms,Check-in,Check-out,Status\r\n");
        for (Map<String, Object> r : admin.reservations(blankToNull(status))) {
            csv.append(csv(r.get("confirmation_number"))).append(',')
               .append(csv(r.get("guest"))).append(',')
               .append(csv(r.get("rooms"))).append(',')
               .append(csv(r.get("check_in_date"))).append(',')
               .append(csv(r.get("check_out_date"))).append(',')
               .append(csv(r.get("status"))).append("\r\n");
        }
        String name = "reservations-" + (blankToNull(status) == null ? "all" : status) + ".csv";
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + name + "\"")
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(csv.toString());
    }

    @GetMapping("/admin/reservations/{id}")
    public String reservation(@PathVariable long id, Model model) {
        model.addAttribute("r", admin.reservation(id));
        model.addAttribute("rooms", admin.reservationRooms(id));
        return "admin/reservation";
    }

    /** Covers confirm booking, cancel booking and update booking status. */
    @PostMapping("/admin/reservations/{id}/status")
    public String reservationStatus(@PathVariable long id, @RequestParam String next,
                                    @RequestParam(required = false) String reason, RedirectAttributes flash) {
        try {
            admin.setReservationStatus(id, next, reason);
            flash.addFlashAttribute("ok", "Booking is now " + next.toLowerCase().replace('_', ' ') + ".");
        } catch (BookingException e) {
            flash.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/admin/reservations/" + id;
    }

    // ---- users ------------------------------------------------------------------------------

    @GetMapping("/admin/users")
    public String users(@RequestParam(required = false) String q, @RequestParam(required = false) String role,
                        @RequestParam(required = false) String page, Model model) {
        Page<Map<String, Object>> pg = Page.of(admin.users(q, blankToNull(role)), page);
        model.addAttribute("users", pg.getItems());
        model.addAttribute("pg", pg);
        model.addAttribute("q", q);
        model.addAttribute("role", blankToNull(role));
        model.addAttribute("roles", admin.roleOptions());
        return "admin/users";
    }

    @GetMapping("/admin/users/new")
    public String newUser(Model model) {
        model.addAttribute("roles", admin.roleOptions());
        return "admin/user-form";
    }

    @PostMapping("/admin/users/new")
    public String addUser(@AuthenticationPrincipal UserDetails me, @RequestParam String username,
                          @RequestParam String fullName, @RequestParam(required = false) String email,
                          @RequestParam String role, @RequestParam String password, @RequestParam String confirm,
                          RedirectAttributes flash) {
        try {
            long id = admin.createUser(admin.userIdFor(me.getUsername()), username, fullName, email, role, password, confirm);
            flash.addFlashAttribute("ok", "User " + username.trim() + " created. They must change the password at first sign-in.");
            return "redirect:/admin/users/" + id;
        } catch (BookingException e) {
            flash.addFlashAttribute("error", e.getMessage());
            return "redirect:/admin/users/new";
        }
    }

    @GetMapping("/admin/users/{id}")
    public String user(@PathVariable long id, Model model) {
        model.addAttribute("u", admin.user(id));
        model.addAttribute("roles", admin.roleOptions());
        return "admin/user";
    }

    @PostMapping("/admin/users/{id}/role")
    public String changeRole(@PathVariable long id, @RequestParam String role,
                             @AuthenticationPrincipal UserDetails me, RedirectAttributes flash) {
        try {
            admin.changeUserRole(admin.userIdFor(me.getUsername()), id, role);
            flash.addFlashAttribute("ok", "Role changed.");
        } catch (BookingException e) {
            flash.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/admin/users/" + id;
    }

    @PostMapping("/admin/users/{id}/password")
    public String resetPassword(@PathVariable long id, @RequestParam String password, @RequestParam String confirm,
                                @AuthenticationPrincipal UserDetails me, RedirectAttributes flash) {
        try {
            admin.resetPassword(admin.userIdFor(me.getUsername()), id, password, confirm);
            flash.addFlashAttribute("ok", "Password reset. The user must change it at the next sign-in.");
        } catch (BookingException e) {
            flash.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/admin/users/" + id;
    }

    @PostMapping("/admin/users/{id}/active")
    public String setActive(@PathVariable long id, @RequestParam boolean active,
                            @AuthenticationPrincipal UserDetails me, RedirectAttributes flash) {
        try {
            admin.setUserActive(admin.userIdFor(me.getUsername()), id, active);
            flash.addFlashAttribute("ok", active ? "User unblocked." : "User blocked.");
        } catch (BookingException e) {
            flash.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/admin/users/" + id;
    }

    // ---- payments -----------------------------------------------------------------------------

    /** Payment list with filters, summary, charts and CSV export. Filters: date range, method, status, search. */
    @GetMapping("/admin/payments")
    public String payments(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                           @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                           @RequestParam(required = false) String method,
                           @RequestParam(required = false) String status,
                           @RequestParam(required = false) String q,
                           @RequestParam(required = false) String page, Model model) {
        PaymentAnalytics.Filter f = analytics.defaultFilter(from, to, validOr(method, PaymentAnalytics.METHODS),
                validOr(status, PaymentAnalytics.STATUSES), q);
        model.addAttribute("filter", f);
        model.addAttribute("methods", PaymentAnalytics.METHODS);
        model.addAttribute("statuses", PaymentAnalytics.STATUSES);
        model.addAttribute("summary", analytics.summary(f));
        Page<Map<String, Object>> pg = Page.of(analytics.rows(f, 500), page);
        model.addAttribute("payments", pg.getItems());
        model.addAttribute("pg", pg);
        model.addAttribute("charts", Map.of(
                "daily", analytics.dailySeries(f),
                "monthly", analytics.monthlySeries(f.to(), 12),
                "methods", analytics.methodSeries(f),
                "status", analytics.statusSeries(f)));
        return "admin/payments";
    }

    /** CSV export of the same filtered list (up to 10,000 rows). */
    @GetMapping(value = "/admin/payments/export.csv")
    public ResponseEntity<String> exportPayments(@RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
                                                 @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
                                                 @RequestParam(required = false) String method,
                                                 @RequestParam(required = false) String status,
                                                 @RequestParam(required = false) String q) {
        PaymentAnalytics.Filter f = analytics.defaultFilter(from, to, validOr(method, PaymentAnalytics.METHODS),
                validOr(status, PaymentAnalytics.STATUSES), q);
        StringBuilder csv = new StringBuilder("﻿");
        csv.append("Date,Invoice,Booking,Guest,Amount,Method,Reference,Status\r\n");
        for (Map<String, Object> p : analytics.rows(f, 10_000)) {
            csv.append(csv(p.get("paid_at") == null ? null : ((java.time.LocalDateTime) p.get("paid_at")).format(CSV_DATE))).append(',')
               .append(csv(p.get("invoice_number"))).append(',')
               .append(csv(p.get("confirmation_number"))).append(',')
               .append(csv(p.get("guest"))).append(',')
               .append(csv(p.get("amount"))).append(',')
               .append(csv(p.get("method"))).append(',')
               .append(csv(p.get("reference"))).append(',')
               .append(csv(p.get("status"))).append("\r\n");
        }
        String name = "payments-" + f.from() + "-to-" + f.to() + ".csv";
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + name + "\"")
                .contentType(new MediaType("text", "csv", StandardCharsets.UTF_8))
                .body(csv.toString());
    }

    private static final java.time.format.DateTimeFormatter CSV_DATE = java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

    /** Returns the value if it is in the allowed list, otherwise null (no filter). */
    private static String validOr(String value, java.util.List<String> allowed) {
        return value != null && allowed.contains(value) ? value : null;
    }

    /**
     * One CSV cell. Quotes values that contain separators, and prefixes cells that start with a
     * formula character so spreadsheet programs do not run them.
     */
    static String csv(Object value) {
        if (value == null) {
            return "";
        }
        String s = value.toString();
        if (!s.isEmpty() && "=+-@\t\r".indexOf(s.charAt(0)) >= 0) {
            s = "'" + s;
        }
        if (s.contains(",") || s.contains("\"") || s.contains("\n") || s.contains("\r") || s.startsWith("'")) {
            s = "\"" + s.replace("\"", "\"\"") + "\"";
        }
        return s;
    }

    // ---- hotel information and room types -------------------------------------------------------

    @GetMapping("/admin/hotel")
    public String hotel(Model model) {
        model.addAttribute("info", admin.hotelInfo());
        return "admin/hotel";
    }

    @PostMapping("/admin/hotel")
    public String saveHotel(@RequestParam String name, @RequestParam String address, @RequestParam String phone,
                            @RequestParam String email, @RequestParam String taxRate, RedirectAttributes flash) {
        try {
            admin.saveHotelInfo(name, address, phone, email, taxRate);
            flash.addFlashAttribute("ok", "Hotel information saved.");
        } catch (BookingException | NumberFormatException e) {
            flash.addFlashAttribute("error", e instanceof BookingException ? e.getMessage() : "Tax rate must be a number");
        }
        return "redirect:/admin/hotel";
    }

    @GetMapping("/admin/room-types")
    public String roomTypes(Model model) {
        model.addAttribute("types", admin.roomTypes());
        return "admin/room-types";
    }

    @PostMapping("/admin/room-types")
    public String saveRoomType(@RequestParam(required = false) Long id, @RequestParam(required = false) String code,
                               @RequestParam String name, @RequestParam BigDecimal price, @RequestParam int capacity,
                               @RequestParam(required = false) String description, RedirectAttributes flash) {
        try {
            admin.saveRoomType(id, code == null ? name : code, name, price, capacity, description);
            flash.addFlashAttribute("ok", "Room type saved. New prices apply to new bookings.");
        } catch (BookingException e) {
            flash.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/admin/room-types";
    }

    // ---- administrator account ----------------------------------------------------------------

    @GetMapping("/admin/account")
    public String account() {
        return "admin/account";
    }

    @PostMapping("/admin/account/password")
    public String changePassword(@AuthenticationPrincipal UserDetails me, @RequestParam String current,
                                 @RequestParam String next, @RequestParam String confirm, RedirectAttributes flash) {
        try {
            admin.changePassword(admin.userIdFor(me.getUsername()), current, next, confirm);
            flash.addFlashAttribute("ok", "Password changed.");
        } catch (BookingException e) {
            flash.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/admin/account";
    }
}
