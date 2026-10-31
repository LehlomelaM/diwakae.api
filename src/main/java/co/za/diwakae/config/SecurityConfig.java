package co.za.diwakae.config;

import co.za.diwakae.auth.JwtAuthenticationFilter;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;

@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http, JwtAuthenticationFilter jwtAuthenticationFilter) throws Exception {
        return http
                .cors(Customizer.withDefaults())
                .csrf(csrf -> csrf.disable())
                .headers(headers -> headers.frameOptions(frame -> frame.sameOrigin()))
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        // register, login, and the MVP2 verify/resend endpoints all live in the
                        // public auth namespace; unverified accounts are rejected by the service,
                        // never by a filter-chain rule.
                        .requestMatchers("/api/auth/**").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/events").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/events/filters").permitAll()
                        // Single-event detail, needed by direct links and the venue edit form.
                        // One path segment only: the nested image paths stay under their own rules.
                        .requestMatchers(HttpMethod.GET, "/api/events/*").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/cities").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/genres").permitAll()
                        // Public contact form; abuse is limited by the nginx limit_req zone.
                        .requestMatchers(HttpMethod.POST, "/api/contact").permitAll()
                        // Event images are written by the app in dev and by nginx in prod; the
                        // public media URL is not an API endpoint and needs no token.
                        .requestMatchers(HttpMethod.GET, "/media/**").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/events").hasRole("VENUE")
                        // Event ownership is enforced by diwakae-event; these rules only prove the
                        // caller is a VENUE.
                        .requestMatchers(HttpMethod.POST, "/api/events/*/images").hasRole("VENUE")
                        // Reorder is narrower than the wildcard below and uses PUT, so it cannot
                        // shadow it: `/images/*` only ever matches DELETE.
                        .requestMatchers(HttpMethod.PUT, "/api/events/*/images/order").hasRole("VENUE")
                        .requestMatchers(HttpMethod.DELETE, "/api/events/*/images/*").hasRole("VENUE")
                        // Single-event edit and delete. These only prove the caller is a VENUE; that
                        // the event belongs to this venue is an EventService rule and stays there.
                        // Both patterns are one path segment, so they cannot shadow the public
                        // GET /api/events/* rule above or the image rules they follow.
                        .requestMatchers(HttpMethod.PATCH, "/api/events/*").hasRole("VENUE")
                        .requestMatchers(HttpMethod.DELETE, "/api/events/*").hasRole("VENUE")
                        // Public venue pages: one venue, and that venue's event list. `*` matches
                        // exactly one segment, so GET /api/venues (the caller's own list) and every
                        // other method under /api/venues/** keep the VENUE rule below.
                        .requestMatchers(HttpMethod.GET, "/api/venues/*/events").permitAll()
                        .requestMatchers(HttpMethod.GET, "/api/venues/*").permitAll()
                        // Every venue endpoint (profile, own-events list, image upload/delete) is
                        // VENUE-only. hasRole("VENUE") is correct here, not hasAuthority("VENUE"):
                        // JwtAuthenticationFilter grants the authority from Role.getAuthority(),
                        // which returns "ROLE_VENUE", and hasRole prefixes ROLE_ for us.
                        .requestMatchers("/api/venues/**").hasRole("VENUE")
                        .requestMatchers("/h2-console/**").permitAll()
                        // Public liveness probe for nginx/uptime monitoring; only the health
                        // endpoint is exposed (management.endpoints.web.exposure.include).
                        .requestMatchers(HttpMethod.GET, "/actuator/health").permitAll()
                        .anyRequest().authenticated())
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)
                .exceptionHandling(ex -> ex
                        .authenticationEntryPoint((request, response, authException) ->
                                response.setStatus(HttpServletResponse.SC_UNAUTHORIZED))
                        .accessDeniedHandler((request, response, accessDeniedException) ->
                                response.setStatus(HttpServletResponse.SC_FORBIDDEN)))
                .build();
    }

    @Bean
    public FilterRegistrationBean<JwtAuthenticationFilter> jwtAuthenticationFilterRegistration(JwtAuthenticationFilter filter) {
        FilterRegistrationBean<JwtAuthenticationFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setEnabled(false);
        return registration;
    }

    /**
     * CORS for the browser frontend. Spring Security picks this bean up automatically and wires
     * it into the chain via {@code .cors(Customizer.withDefaults())}; no {@code CorsFilter}
     * servlet bean is registered (that would run CORS twice).
     *
     * <p>{@code app.cors.allowed-origins} is the exact origin allow-list used everywhere,
     * production included. {@code app.cors.allowed-origin-patterns} is empty by default and is
     * only populated by {@code application-dev.properties} (profile {@code dev}), where it adds
     * {@code http://localhost:*} so the Vite dev server can use any local port. Patterns are
     * never {@code "*"}.
     */
    @Bean
    public UrlBasedCorsConfigurationSource corsConfigurationSource(
            @Value("${app.cors.allowed-origins:http://localhost:5173}") List<String> allowedOrigins,
            @Value("${app.cors.allowed-origin-patterns:}") List<String> allowedOriginPatterns) {
        return buildCorsConfigurationSource(allowedOrigins, allowedOriginPatterns);
    }

    /**
     * Builds the CORS source from an exact allow-list plus optional origin patterns. Package-private
     * so tests can exercise the exact-origin (production-style) and pattern (dev) behaviour without
     * booting a profile-specific context.
     */
    static UrlBasedCorsConfigurationSource buildCorsConfigurationSource(
            List<String> allowedOrigins, List<String> allowedOriginPatterns) {
        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(allowedOrigins);
        if (!allowedOriginPatterns.isEmpty()) {
            configuration.setAllowedOriginPatterns(allowedOriginPatterns);
        }
        configuration.setAllowedMethods(List.of("GET", "POST", "PATCH", "PUT", "DELETE"));
        configuration.setAllowedHeaders(List.of("Authorization", "Content-Type"));
        // Origins are explicit allow-list entries, so we must not send credentials; never
        // combine allowCredentials(true) with a wildcard origin.
        configuration.setAllowCredentials(false);

        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", configuration);
        return source;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}