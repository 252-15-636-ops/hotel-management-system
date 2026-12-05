package com.hotelweb.web;

import com.hotelweb.service.AdminService;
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

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Roles and their web permissions. Only the administrator (WEB_ROLES) can open these pages. */
@Controller
public class RoleController {

    /** Permission groups for the checkboxes, in the order they are shown. */
    static final Map<String, List<String>> GROUPS = new LinkedHashMap<>();
    static {
        GROUPS.put("Dashboard", List.of("WEB_DASHBOARD"));
        GROUPS.put("Rooms", List.of("WEB_ROOMS_VIEW", "WEB_ROOMS_EDIT"));
        GROUPS.put("Reservations", List.of("WEB_RESERVATIONS"));
        GROUPS.put("Payments", List.of("WEB_PAYMENTS"));
        GROUPS.put("Room types", List.of("WEB_ROOM_TYPES"));
        GROUPS.put("Users", List.of("WEB_USERS"));
        GROUPS.put("Hotel info", List.of("WEB_HOTEL"));
        GROUPS.put("Roles", List.of("WEB_ROLES"));
    }

    private final AdminService admin;

    public RoleController(AdminService admin) {
        this.admin = admin;
    }

    @GetMapping("/admin/roles")
    public String list(Model model) {
        model.addAttribute("roles", admin.roles());
        return "admin/roles";
    }

    @GetMapping("/admin/roles/new")
    public String newRole(Model model) {
        model.addAttribute("groups", GROUPS);
        model.addAttribute("chosen", List.of());
        model.addAttribute("editing", false);
        return "admin/role-form";
    }

    @PostMapping("/admin/roles/new")
    public String create(@AuthenticationPrincipal UserDetails me, @RequestParam String code, @RequestParam String name,
                         @RequestParam(required = false) String description,
                         @RequestParam(name = "permission", required = false) List<String> permission,
                         RedirectAttributes flash) {
        try {
            admin.createRole(admin.userIdFor(me.getUsername()), code, name, description, permission == null ? List.of() : permission);
            flash.addFlashAttribute("ok", "Role created.");
            return "redirect:/admin/roles";
        } catch (BookingException e) {
            flash.addFlashAttribute("error", e.getMessage());
            return "redirect:/admin/roles/new";
        }
    }

    @GetMapping("/admin/roles/{id:[0-9]+}/edit")
    public String edit(@PathVariable long id, Model model) {
        Map<String, Object> role = admin.role(id);
        model.addAttribute("role", role);
        model.addAttribute("groups", GROUPS);
        model.addAttribute("chosen", admin.rolePermissionCodes(id));
        model.addAttribute("editing", true);
        model.addAttribute("protectedRole", admin.isProtectedRole((String) role.get("code")));
        model.addAttribute("deletable", admin.isDeletableRole((String) role.get("code")));
        return "admin/role-form";
    }

    @PostMapping("/admin/roles/{id:[0-9]+}/edit")
    public String update(@PathVariable long id, @AuthenticationPrincipal UserDetails me, @RequestParam String name,
                         @RequestParam(required = false) String description,
                         @RequestParam(name = "permission", required = false) List<String> permission,
                         RedirectAttributes flash) {
        try {
            admin.updateRole(admin.userIdFor(me.getUsername()), id, name, description, permission == null ? List.of() : permission);
            flash.addFlashAttribute("ok", "Role saved.");
            return "redirect:/admin/roles";
        } catch (BookingException e) {
            flash.addFlashAttribute("error", e.getMessage());
            return "redirect:/admin/roles/" + id + "/edit";
        }
    }

    @PostMapping("/admin/roles/{id:[0-9]+}/delete")
    public String delete(@PathVariable long id, @AuthenticationPrincipal UserDetails me, RedirectAttributes flash) {
        try {
            admin.deleteRole(admin.userIdFor(me.getUsername()), id);
            flash.addFlashAttribute("ok", "Role deleted.");
        } catch (BookingException e) {
            flash.addFlashAttribute("error", e.getMessage());
        }
        return "redirect:/admin/roles";
    }
}
