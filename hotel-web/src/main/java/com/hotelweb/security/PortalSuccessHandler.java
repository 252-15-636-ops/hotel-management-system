package com.hotelweb.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;

import java.io.IOException;
import java.util.Collection;
import java.util.Set;

/**
 * After sign-in, sends the user to the right home page. A user whose role is not allowed on this
 * portal (for example a customer on the admin login, or housekeeping staff on either login) is signed out again.
 */
public class PortalSuccessHandler implements AuthenticationSuccessHandler {

    private final Set<String> allowedRoles;
    private final String successPath;
    private final String wrongPortalPath;

    public PortalSuccessHandler(Collection<String> allowedRoles, String successPath, String wrongPortalPath) {
        this.allowedRoles = Set.copyOf(allowedRoles);
        this.successPath = successPath;
        this.wrongPortalPath = wrongPortalPath;
    }

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response,
                                        Authentication authentication) throws IOException {
        boolean allowed = authentication.getAuthorities().stream()
                .map(a -> a.getAuthority().replaceFirst("^ROLE_", ""))
                .anyMatch(allowedRoles::contains);
        if (!allowed) {
            SecurityContextHolder.clearContext();
            request.getSession().invalidate();
            response.sendRedirect(wrongPortalPath);
            return;
        }
        response.sendRedirect(successPath);
    }
}
