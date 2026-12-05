package com.hotelweb.security;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.AuthenticationSuccessHandler;

import java.io.IOException;
import java.util.Set;
import java.util.function.Predicate;

/**
 * After sign-in, sends the user to the right home page. A user who is not allowed on this portal is signed out again
 * and sent back to the login page with a message.
 */
public class PortalSuccessHandler implements AuthenticationSuccessHandler {

    /** Allowed when the user has at least one of these authorities. */
    private final Predicate<Set<String>> allowed;
    private final String successPath;
    private final String wrongPortalPath;

    public PortalSuccessHandler(Predicate<Set<String>> allowed, String successPath, String wrongPortalPath) {
        this.allowed = allowed;
        this.successPath = successPath;
        this.wrongPortalPath = wrongPortalPath;
    }

    /** Staff portal: any user with at least one web permission (WEB_...). */
    public static PortalSuccessHandler staff(String successPath, String wrongPortalPath) {
        return new PortalSuccessHandler(names -> names.stream().anyMatch(n -> n.startsWith("WEB_")),
                successPath, wrongPortalPath);
    }

    /** Customer portal: users with the CUSTOMER role. */
    public static PortalSuccessHandler customer(String successPath, String wrongPortalPath) {
        return new PortalSuccessHandler(names -> names.contains("ROLE_CUSTOMER"), successPath, wrongPortalPath);
    }

    @Override
    public void onAuthenticationSuccess(HttpServletRequest request, HttpServletResponse response,
                                        Authentication authentication) throws IOException {
        Set<String> names = authentication.getAuthorities().stream()
                .map(GrantedAuthority::getAuthority)
                .collect(java.util.stream.Collectors.toSet());
        if (!allowed.test(names)) {
            SecurityContextHolder.clearContext();
            request.getSession().invalidate();
            response.sendRedirect(wrongPortalPath);
            return;
        }
        response.sendRedirect(successPath);
    }
}
