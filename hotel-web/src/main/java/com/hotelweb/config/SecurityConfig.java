package com.hotelweb.config;

import com.hotelweb.security.PortalSuccessHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.authorization.AuthorizationDecision;
import org.springframework.security.authorization.AuthorizationManager;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.access.intercept.RequestAuthorizationContext;

/**
 * Two sign-in areas:
 *  - Staff:    /admin-login and /admin/**  (any user with at least one WEB_ permission; each page needs its own permission)
 *  - Customer: /user-login, /user-register and /user/**  (role CUSTOMER)
 *  - Everything else (home page, styles) is public.
 * Passwords use BCrypt, the same hashes the desktop application stores.
 *
 * Page access is decided by permissions (WEB_...) loaded from the role_permissions table, not by role name.
 * The first matching rule wins, so the specific paths come before the general ones.
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }

    /** Any signed-in staff member (at least one WEB_ permission). Used for pages every staff role may open. */
    static AuthorizationManager<RequestAuthorizationContext> staffOnly() {
        return (authentication, context) -> {
            boolean staff = authentication.get() != null && authentication.get().getAuthorities().stream()
                    .anyMatch(a -> a.getAuthority().startsWith("WEB_"));
            return new AuthorizationDecision(staff);
        };
    }

    @Bean
    @Order(1)
    SecurityFilterChain adminChain(HttpSecurity http) throws Exception {
        http.securityMatcher("/admin-login", "/admin", "/admin/**")
            .authorizeHttpRequests(a -> a
                .requestMatchers("/admin-login").permitAll()
                .requestMatchers("/admin").hasAuthority("WEB_DASHBOARD")
                .requestMatchers("/admin/account", "/admin/account/**").access(staffOnly())
                .requestMatchers(HttpMethod.GET, "/admin/rooms", "/admin/rooms/{id:[0-9]+}").hasAuthority("WEB_ROOMS_VIEW")
                .requestMatchers("/admin/rooms", "/admin/rooms/**").hasAuthority("WEB_ROOMS_EDIT")
                .requestMatchers("/admin/reservations", "/admin/reservations/**").hasAuthority("WEB_RESERVATIONS")
                .requestMatchers("/admin/payments", "/admin/payments/**").hasAuthority("WEB_PAYMENTS")
                .requestMatchers("/admin/room-types", "/admin/room-types/**").hasAuthority("WEB_ROOM_TYPES")
                .requestMatchers("/admin/users", "/admin/users/**").hasAuthority("WEB_USERS")
                .requestMatchers("/admin/hotel").hasAuthority("WEB_HOTEL")
                .requestMatchers("/admin/roles", "/admin/roles/**").hasAuthority("WEB_ROLES")
                .anyRequest().access(staffOnly()))
            .formLogin(f -> f
                .loginPage("/admin-login")
                .loginProcessingUrl("/admin-login")
                .successHandler(PortalSuccessHandler.staff("/admin", "/admin-login?wrongportal"))
                .failureUrl("/admin-login?error")
                .permitAll())
            .logout(l -> l
                .logoutUrl("/admin/logout")
                .logoutSuccessUrl("/")
                .invalidateHttpSession(true)
                .deleteCookies("JSESSIONID"));
        return http.build();
    }

    @Bean
    @Order(2)
    SecurityFilterChain customerChain(HttpSecurity http) throws Exception {
        http.securityMatcher("/user-login", "/user-register", "/user", "/user/**")
            .authorizeHttpRequests(a -> a
                .requestMatchers("/user-login", "/user-register").permitAll()
                .anyRequest().hasRole("CUSTOMER"))
            .formLogin(f -> f
                .loginPage("/user-login")
                .loginProcessingUrl("/user-login")
                .successHandler(PortalSuccessHandler.customer("/user", "/user-login?wrongportal"))
                .failureUrl("/user-login?error")
                .permitAll())
            .logout(l -> l
                .logoutUrl("/user/logout")
                .logoutSuccessUrl("/")
                .invalidateHttpSession(true)
                .deleteCookies("JSESSIONID"));
        return http.build();
    }

    @Bean
    @Order(3)
    SecurityFilterChain publicChain(HttpSecurity http) throws Exception {
        http.authorizeHttpRequests(a -> a.anyRequest().permitAll());
        return http.build();
    }
}
