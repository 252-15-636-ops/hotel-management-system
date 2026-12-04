package com.hotelweb.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;

import java.io.IOException;

/**
 * After sign-in, sends the user to the right home page. A user who signs in through the wrong
 * portal (an administrator on the customer login, or a customer on the admin login) is signed out again.
 */
public class PortalSuccessHandler implements AuthenticationSuccessHandler {

    private final String requiredRole;
    private final String successPath;
    private final String wrongPortalPath;

    public PortalSuccessHandler(String requiredRole, String successPath, String wrongPortalPath) {
        this.requiredRole = requiredRole;
        this.successPath = successPath;
        this.wrongPortalPath = wrongPortalPath;
    }

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response,
                                        Authentication authentication) throws IOException {
        boolean allowed = authentication.getAuthorities().stream()
                .anyMatch(a -> a.getAuthority().equals("ROLE_" + requiredRole));
        if (!allowed) {
            SecurityContextHolder.clearContext();
            request.getSession().invalidate();
            response.sendRedirect(wrongPortalPath);
            return;
        }
        response.sendRedirect(successPath);
    }
}
