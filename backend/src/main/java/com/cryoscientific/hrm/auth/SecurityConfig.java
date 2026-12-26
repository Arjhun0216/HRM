package com.cryoscientific.hrm.auth;

import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.Arrays;
import java.util.List;

/**
 * Defines CORS, JWT filter order, and role-based access rules for CryoHRM.
 */
@Configuration
@EnableWebSecurity
@RequiredArgsConstructor
public class SecurityConfig {

    private final JwtAuthFilter jwtAuthFilter;

    @Value("${app.cors.allowed-origins:http://localhost:5173}")
    private String allowedOrigins;

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                .csrf(AbstractHttpConfigurer::disable)
                .cors(cors -> cors.configurationSource(corsConfigurationSource()))
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint((req, res, e) -> {
                            res.setStatus(HttpStatus.UNAUTHORIZED.value());
                            res.setContentType(MediaType.APPLICATION_JSON_VALUE);
                            res.getWriter().write("{\"status\":401,\"message\":\"Authentication required.\"}");
                        })
                        .accessDeniedHandler((req, res, e) -> {
                            res.setStatus(HttpStatus.FORBIDDEN.value());
                            res.setContentType(MediaType.APPLICATION_JSON_VALUE);
                            res.getWriter().write("{\"status\":403,\"message\":\"Access denied for your role.\"}");
                        })
                )
                .authorizeHttpRequests(auth -> auth
                        // Bundled React SPA shell & static assets (contain NO private data; all /api/** calls stay protected)
                        .requestMatchers(HttpMethod.GET,
                                "/",
                                "/index.html",
                                "/favicon.ico",
                                "/assets/**",
                                "/*.js",
                                "/*.css",
                                "/*.svg",
                                "/*.png",
                                "/*.jpg",
                                "/*.webp",
                                "/*.woff2",
                                "/login",
                                "/admin",
                                "/admin/**",
                                "/employee",
                                "/employee/**"
                        ).permitAll()

                        .requestMatchers(HttpMethod.GET, "/api/health").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/auth/login").permitAll()
                        .requestMatchers(HttpMethod.OPTIONS, "/**").permitAll()

                        // ZKTeco ADMS device endpoints use device verification inside IclockController
                        .requestMatchers("/iclock/**").permitAll()

                        // Manager (HR_ADMIN / MANAGER) & Department Head read-scoped endpoints
                        .requestMatchers(HttpMethod.GET,
                                "/api/departments/**",
                                "/api/employees/**",
                                "/api/attendance/daily",
                                "/api/leaves",
                                "/api/leaves/employee-summary/**",
                                "/api/dashboard/hr/**",
                                "/api/reports/**"
                        ).hasAnyRole("HR_ADMIN", "MANAGER", "DEPARTMENT_HEAD")

                        // Leave approvals allowed for Manager, HR_ADMIN & Department Head (2-step rules enforced in controller)
                        .requestMatchers(HttpMethod.POST,
                                "/api/leaves/*/approve",
                                "/api/leaves/*/reject"
                        ).hasAnyRole("HR_ADMIN", "MANAGER", "DEPARTMENT_HEAD")

                        // Granted leave quota updates allowed for Manager, HR_ADMIN & Department Head (controller scopes to department)
                        .requestMatchers(HttpMethod.PUT,
                                "/api/leaves/employee-quota/**"
                        ).hasAnyRole("HR_ADMIN", "MANAGER", "DEPARTMENT_HEAD")

                        // Attendance processing allowed for HR_ADMIN & MANAGER (manual override stays HR_ADMIN only)
                        .requestMatchers(HttpMethod.POST,
                                "/api/attendance/process"
                        ).hasAnyRole("HR_ADMIN", "MANAGER")

                        // HR_ADMIN (Manager) only modules & mutations
                        .requestMatchers(
                                "/api/departments/**",
                                "/api/employees/**",
                                "/api/auth/users/**",
                                "/api/biometric/**",
                                "/api/shifts/**",
                                "/api/leaves/**",
                                "/api/attendance/**",
                                "/api/audit-logs/**",
                                "/api/dashboard/hr/**",
                                "/api/notifications/**"
                        ).hasRole("HR_ADMIN")

                        // Authenticated user self-service endpoints
                        .requestMatchers(
                                "/api/me/**",
                                "/api/dashboard/me",
                                "/api/auth/me",
                                "/api/auth/logout",
                                "/api/auth/change-password"
                        ).authenticated()

                        .anyRequest().denyAll()
                )
                .addFilterBefore(jwtAuthFilter, UsernamePasswordAuthenticationFilter.class);

        return http.build();
    }

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration config = new CorsConfiguration();
        List<String> origins = Arrays.stream(allowedOrigins.split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toList();
        config.setAllowedOrigins(origins);
        config.setAllowedMethods(List.of("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        config.setAllowedHeaders(List.of("Authorization", "Content-Type", "Accept"));
        config.setAllowCredentials(true);
        config.setMaxAge(3600L);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", config);
        return source;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }
}
