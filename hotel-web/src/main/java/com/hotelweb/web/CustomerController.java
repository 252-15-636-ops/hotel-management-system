package com.hotelweb.web;

import com.hotelweb.service.CustomerService;
import com.hotelweb.service.CustomerService.BookingException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.servlet.mvc.support.RedirectAttributes;

import java.math.BigDecimal;
import java.time.LocalDate;

/** Customer pages: rooms, search, booking, my bookings, cancellation, payment. */
@Controller
public class CustomerController {

    private final CustomerService customers;

    public CustomerController(CustomerService customers) {
        this.customers = customers;
    }

    private long me(UserDetails user) {
        return customers.userIdFor(user.getUsername());
    }

    @GetMapping("/user")
    public String dashboard(@AuthenticationPrincipal UserDetails user, Model model) {
        long id = me(user);
        model.addAttribute("profile", customers.profile(id));
        model.addAttribute("bookings", customers.myBookings(id));
        return "user/dashboard";
    }

    @GetMapping("/user/rooms")
    public String rooms(@AuthenticationPrincipal UserDetails user, Model model) {
        model.addAttribute("rooms", customers.allRooms());
        return "user/rooms";
    }

    @GetMapping("/user/search")
    public String search(@RequestParam(required = false) String checkIn,
                         @RequestParam(required = false) String checkOut,
                         @RequestParam(defaultValue = "1") int guests,
                         @RequestParam(required = false) String category,
                         Model model) {
        model.addAttribute("categories", customers.categories());
        model.addAttribute("guests", guests);
        model.addAttribute("category", category);
        if (checkIn != null && checkOut != null && !checkIn.isBlank() && !checkOut.isBlank()) {
            LocalDate in = LocalDate.parse(checkIn);
            LocalDate out = LocalDate.parse(checkOut);
            model.addAttribute("checkIn", in);
            model.addAttribute("checkOut", out);
            try {
                model.addAttribute("results", customers.search(in, out, guests, blank(category)));
            } catch (BookingException e) {
                model.addAttribute("error", e.getMessage());
            }
        }
        return "user/search";
    }

    @PostMapping("/user/book")
    public String book(@AuthenticationPrincipal UserDetails user, @RequestParam long roomId,
                       @RequestParam String checkIn, @RequestParam String checkOut,
                       @RequestParam int guests, RedirectAttributes flash) {
        try {
            long reservationId = customers.book(me(user), roomId, LocalDate.parse(checkIn), LocalDate.parse(checkOut), guests);
            flash.addFlashAttribute("ok", "Booking request sent. The hotel will confirm it shortly.");
            return "redirect:/user/bookings/" + reservationId;
        } catch (BookingException e) {
            flash.addFlashAttribute("error", e.getMessage());
            return "redirect:/user/search?checkIn=" + checkIn + "&checkOut=" + checkOut + "&guests=" + guests;
        }
    }

    @GetMapping("/user/bookings")
    public String bookings(@AuthenticationPrincipal UserDetails user, Model model) {
        model.addAttribute("bookings", customers.myBookings(me(user)));
        return "user/bookings";
    }

    @GetMapping("/user/bookings/{id}")
    public String booking(@AuthenticationPrincipal UserDetails user, @PathVariable long id, Model model) {
        try {
            long userId = me(user);
            model.addAttribute("b", customers.myBooking(userId, id));
            model.addAttribute("bill", customers.bill(userId, id));
            return "user/booking";
        } catch (BookingException e) {
            return "redirect:/user/bookings";
        }
    }

    @PostMapping("/user/bookings/{id}/cancel")
    public String cancel(@AuthenticationPrincipal UserDetails user, @PathVariable long id,
                         @RequestParam(required = false) String reason, RedirectAttributes flash) {
        try {
            customers.cancel(me(user), id, reason);
            flash.addFlashAttribute("ok", "Your booking was cancelled.");
        } catch (BookingException e) {
            flash.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/user/bookings/" + id;
    }

    @PostMapping("/user/bookings/{id}/pay")
    public String pay(@AuthenticationPrincipal UserDetails user, @PathVariable long id,
                      @RequestParam BigDecimal amount, @RequestParam String cardLast4, RedirectAttributes flash) {
        try {
            customers.pay(me(user), id, amount, cardLast4.trim());
            flash.addFlashAttribute("ok", "Payment of " + amount.toPlainString() + " recorded.");
        } catch (BookingException e) {
            flash.addFlashAttribute("error", e.getMessage());
        } catch (RuntimeException e) {
            flash.addFlashAttribute("error", "Payment could not be recorded. Check the amount and card digits.");
        }
        return "redirect:/user/bookings/" + id;
    }

    @GetMapping("/user/payments")
    public String payments(@AuthenticationPrincipal UserDetails user, Model model) {
        model.addAttribute("payments", customers.myPayments(me(user)));
        return "user/payments";
    }

    private static String blank(String s) {
        return s == null || s.isBlank() ? null : s;
    }
}
