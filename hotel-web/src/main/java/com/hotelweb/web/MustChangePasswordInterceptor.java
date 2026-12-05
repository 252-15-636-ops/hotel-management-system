package com.hotelweb.web;

import com.hotelweb.service.AdminService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.io.IOException;

/**
 * Users whose password was set by an administrator must change it before using the staff pages.
 * Until they do, every staff page redirects to My account. Account and sign-out stay open.
 */
@Component
public class MustChangePasswordInterceptor implements HandlerInterceptor {

    private final AdminService admin;

    public MustChangePasswordInterceptor(AdminService admin) {
        this.admin = admin;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws IOException {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof UserDetails user)) {
            return true;
        }
        String path = request.getRequestURI();
        if (path.startsWith("/admin/account") || path.equals("/admin/logout")) {
            return true;
        }
        if (admin.mustChangePassword(user.getUsername())) {
            response.sendRedirect(request.getContextPath() + "/admin/account?mustChange");
            return false;
        }
        return true;
    }
}
