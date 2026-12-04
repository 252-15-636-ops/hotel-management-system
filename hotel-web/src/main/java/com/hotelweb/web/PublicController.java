package com.hotelweb.web;

import com.hotelweb.service.CustomerService;
import com.hotelweb.service.CustomerService.BookingException;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;

/** Home page, the two sign-in pages, and customer registration. */
@Controller
public class PublicController {

    private final CustomerService customers;

    public PublicController(CustomerService customers) {
        this.customers = customers;
    }

    @GetMapping("/")
    public String home() {
        return "index";
    }

    @GetMapping("/admin-login")
    public String adminLogin() {
        return "admin-login";
    }

    @GetMapping("/user-login")
    public String userLogin() {
        return "user-login";
    }

    @GetMapping("/user-register")
    public String registerForm() {
        return "user-register";
    }

    @PostMapping("/user-register")
    public String register(@RequestParam String username, @RequestParam String password,
                           @RequestParam String confirm, @RequestParam String fullName,
                           @RequestParam String email, @RequestParam String phone, Model model) {
        try {
            if (!password.equals(confirm)) {
                throw new BookingException("The passwords do not match");
            }
            customers.register(username.trim(), password, fullName, email, phone);
            return "redirect:/user-login?registered";
        } catch (BookingException e) {
            model.addAttribute("error", e.getMessage());
            model.addAttribute("username", username);
            model.addAttribute("fullName", fullName);
            model.addAttribute("email", email);
            model.addAttribute("phone", phone);
            return "user-register";
        }
    }
}
