package com.hotelweb.config;

import com.hotelweb.security.PortalSuccessHandler;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

import java.util.List;

/**
 * Two sign-in areas:
 *  - Administrator: /admin-login and /admin/**     (role ADMIN)
 *  - Customer:      /user-login, /user-register and /user/**  (role CUSTOMER)
 *  - Everything else (home page, styles) is public.
 * Passwords use BCrypt, the same hashes the desktop application stores.
 */
@Configuration
@EnableWebSecurity
public class SecurityConfig {

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }

    /** Staff roles that may sign in to the admin portal. Each one gets its own dashboard and menu. */
    static final String[] STAFF_ROLES = {"ADMIN", "MANAGER", "RECEPTIONIST", "ACCOUNTANT"};

    @Bean
    @Order(1)
    SecurityFilterChain adminChain(HttpSecurity http) throws Exception {
        // First matching rule wins, so the specific paths come before the general ones.
        http.securityMatcher("/admin-login", "/admin", "/admin/**")
            .authorizeHttpRequests(a -> a
                .requestMatchers("/admin-login").permitAll()
                .requestMatchers("/admin", "/admin/account", "/admin/account/**").hasAnyRole(STAFF_ROLES)
                .requestMatchers(HttpMethod.GET, "/admin/rooms", "/admin/rooms/{id:[0-9]+}").hasAnyRole("ADMIN", "MANAGER", "RECEPTIONIST")
                .requestMatchers("/admin/rooms", "/admin/rooms/**").hasAnyRole("ADMIN", "MANAGER")
                .requestMatchers("/admin/reservations", "/admin/reservations/**").hasAnyRole("ADMIN", "MANAGER", "RECEPTIONIST")
                .requestMatchers("/admin/payments", "/admin/payments/**").hasAnyRole("ADMIN", "MANAGER", "ACCOUNTANT")
                .requestMatchers("/admin/room-types", "/admin/room-types/**").hasAnyRole("ADMIN", "MANAGER")
                .requestMatchers("/admin/users/**", "/admin/hotel").hasRole("ADMIN")
                .anyRequest().hasRole("ADMIN"))
            .formLogin(f -> f
                .loginPage("/admin-login")
                .loginProcessingUrl("/admin-login")
                .successHandler(new PortalSuccessHandler(List.of(STAFF_ROLES), "/admin", "/admin-login?wrongportal"))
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
                .successHandler(new PortalSuccessHandler(List.of("CUSTOMER"), "/user", "/user-login?wrongportal"))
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
