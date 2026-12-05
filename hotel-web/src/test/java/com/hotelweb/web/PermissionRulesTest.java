package com.hotelweb.web;

import com.hotelweb.config.SecurityConfig;
import com.hotelweb.service.AdminService;
import com.hotelweb.service.PaymentAnalytics;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Page access follows the web permissions (WEB_...), not role names.
 * Each test signs in as a user with a given set of authorities and checks the HTTP status of a page:
 * 200 when allowed, 403 when refused.
 */
@WebMvcTest(controllers = {AdminController.class, RoleController.class})
@Import(SecurityConfig.class)
class PermissionRulesTest {

    @Autowired
    private MockMvc mvc;

    @MockitoBean
    private AdminService admin;

    @MockitoBean
    private PaymentAnalytics analytics;

    @MockitoBean
    private MustChangePasswordInterceptor mustChange;

    @org.junit.jupiter.api.BeforeEach
    void letRequestsThroughTheInterceptor() throws Exception {
        when(mustChange.preHandle(any(), any(), any())).thenReturn(true);
    }

    /** Minimal data so the payments page can render. */
    private void stubPayments() {
        LocalDate today = LocalDate.now();
        when(analytics.defaultFilter(any(), any(), any(), any(), any()))
                .thenReturn(new PaymentAnalytics.Filter(today.minusDays(29), today, null, null, null));
        when(analytics.summary(any())).thenReturn(Map.of(
                "total", BigDecimal.ZERO, "completed_count", 0L, "failed_count", 0L, "average", BigDecimal.ZERO));
        when(analytics.dailySeries(any())).thenReturn(Map.of("labels", java.util.List.of(), "values", java.util.List.of()));
        when(analytics.monthlySeries(any(), anyInt())).thenReturn(Map.of("labels", java.util.List.of(), "values", java.util.List.of()));
        when(analytics.methodSeries(any())).thenReturn(Map.of("labels", java.util.List.of(), "values", java.util.List.of()));
        when(analytics.statusSeries(any())).thenReturn(Map.of("labels", java.util.List.of(), "values", java.util.List.of()));
    }

    // ---- built-in style roles, given by their permissions ----

    @Test
    @WithMockUser(username = "reception", authorities = {"ROLE_RECEPTIONIST", "WEB_DASHBOARD", "WEB_ROOMS_VIEW", "WEB_RESERVATIONS"})
    void receptionCanViewRoomsButNotPaymentsUsersOrNewRooms() throws Exception {
        stubPayments();
        mvc.perform(get("/admin/rooms")).andExpect(status().isOk());
        mvc.perform(get("/admin/payments")).andExpect(status().isForbidden());
        mvc.perform(get("/admin/users")).andExpect(status().isForbidden());
        mvc.perform(get("/admin/rooms/new")).andExpect(status().isForbidden());
        mvc.perform(get("/admin/hotel")).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "accounts", authorities = {"ROLE_ACCOUNTANT", "WEB_DASHBOARD", "WEB_PAYMENTS"})
    void accountantCanViewPaymentsButNotRooms() throws Exception {
        stubPayments();
        mvc.perform(get("/admin/payments")).andExpect(status().isOk());
        mvc.perform(get("/admin/rooms")).andExpect(status().isForbidden());
        mvc.perform(get("/admin/reservations")).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "manager", authorities = {"ROLE_MANAGER", "WEB_DASHBOARD", "WEB_ROOMS_VIEW",
            "WEB_ROOMS_EDIT", "WEB_RESERVATIONS", "WEB_PAYMENTS", "WEB_ROOM_TYPES"})
    void managerCanEditRoomsButNotUsersOrHotelInfo() throws Exception {
        mvc.perform(get("/admin/rooms/new")).andExpect(status().isOk());
        mvc.perform(get("/admin/room-types")).andExpect(status().isOk());
        mvc.perform(get("/admin/users")).andExpect(status().isForbidden());
        mvc.perform(get("/admin/hotel")).andExpect(status().isForbidden());
        mvc.perform(get("/admin/roles")).andExpect(status().isForbidden());
    }

    // ---- a custom role with a single permission ----

    @Test
    @WithMockUser(username = "cashier", authorities = {"ROLE_SUPERVISOR", "WEB_PAYMENTS"})
    void customRoleWithOnlyPaymentsOpensPaymentsAndNothingElse() throws Exception {
        stubPayments();
        mvc.perform(get("/admin/payments")).andExpect(status().isOk());
        mvc.perform(get("/admin/payments/export.csv")).andExpect(status().isOk());
        mvc.perform(get("/admin/rooms")).andExpect(status().isForbidden());
        mvc.perform(get("/admin/reservations")).andExpect(status().isForbidden());
        mvc.perform(get("/admin/users")).andExpect(status().isForbidden());
        mvc.perform(get("/admin/roles")).andExpect(status().isForbidden());
        mvc.perform(get("/admin/hotel")).andExpect(status().isForbidden());
        mvc.perform(get("/admin/room-types")).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "cashier", authorities = {"ROLE_SUPERVISOR", "WEB_PAYMENTS"})
    void customRoleCanStillOpenItsOwnAccountPage() throws Exception {
        mvc.perform(get("/admin/account")).andExpect(status().isOk());
    }

    // ---- administrator and customers ----

    @Test
    @WithMockUser(username = "admin", authorities = {"ROLE_ADMIN", "WEB_DASHBOARD", "WEB_ROOMS_VIEW",
            "WEB_ROOMS_EDIT", "WEB_RESERVATIONS", "WEB_PAYMENTS", "WEB_ROOM_TYPES", "WEB_USERS", "WEB_HOTEL", "WEB_ROLES"})
    void administratorCanOpenRolesAndUsers() throws Exception {
        mvc.perform(get("/admin/roles")).andExpect(status().isOk());
        mvc.perform(get("/admin/roles/new")).andExpect(status().isOk());
        mvc.perform(get("/admin/users")).andExpect(status().isOk());
        mvc.perform(get("/admin/users/new")).andExpect(status().isOk());
    }

    @Test
    @WithMockUser(username = "nodia", authorities = {"ROLE_CUSTOMER"})
    void customerCannotOpenStaffPages() throws Exception {
        mvc.perform(get("/admin/account")).andExpect(status().isForbidden());
        mvc.perform(get("/admin/rooms")).andExpect(status().isForbidden());
        mvc.perform(get("/admin/roles")).andExpect(status().isForbidden());
    }

    @Test
    @WithMockUser(username = "nodia", authorities = {"ROLE_CUSTOMER"})
    void roleChangesAreNotPossibleWithoutRolesPermission() throws Exception {
        mvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post("/admin/roles/1/delete")
                        .with(csrf()))
                .andExpect(status().isForbidden());
    }
}
