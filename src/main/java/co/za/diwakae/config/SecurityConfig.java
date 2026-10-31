package co.za.diwakae.config;

import co.za.diwakae.auth.JwtAuthenticationFilter;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AuthorizeHttpRequestsConfigurer;
import org.springframework.security.config.annotation.web.configurers.ExceptionHandlingConfigurer;
import org.springframework.security.config.annotation.web.configurers.HeadersConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.header.writers.DelegatingRequestMatcherHeaderWriter;
import org.springframework.security.web.header.writers.frameoptions.XFrameOptionsHeaderWriter;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;

/**
 * The API's authorization policy: which request may reach which endpoint, and how a bearer token
 * becomes a {@code SecurityContext}.
 *
 * <p>This class has one reason to change: the URL access rules and the filter wiring that enforces
 * them. CORS lives in {@link CorsConfig}; password hashing stays here because the chain has no
 * other authentication provider to configure.
 *
 * <p><strong>Documented deviation:</strong> denials produced by this filter chain are status-only
 * (401 or 403 with an empty body) by design. They are not routed through
 * {@code GlobalExceptionHandler} and deliberately carry no {@code ErrorResponse}. The security
 * layer must not hand-roll error JSON, and the documented API contract for every protected
 * endpoint is an empty 401/403 response.
 */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    private static final RequestMatcher H2_CONSOLE = PathPatternRequestMatcher.withDefaults()
            .matcher("/h2-console/**");

    @Bean
    public SecurityFilterChain securityFilterChain(
            HttpSecurity http, JwtAuthenticationFilter jwtAuthenticationFilter) throws Exception {
        return http
                .cors(Customizer.withDefaults())
                .csrf(csrf -> csrf.disable())
                .headers(SecurityConfig::configureResponseHeaders)
                .sessionManagement(session ->
                        session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(SecurityConfig::configureAuthorization)
                .addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class)
                .exceptionHandling(SecurityConfig::configureExceptionHandling)
                .build();
    }

    /**
     * Applies the default security headers but scopes the one relaxation to the H2 console.
     *
     * <p>The console renders itself inside a frame, so it needs {@code SAMEORIGIN}. Every other
     * response keeps Spring Security's default {@code DENY}; the relaxation is not global and does
     * not depend on a profile. The default {@code XFrameOptionsHeaderWriter} is disabled so exactly
     * one of the two path-scoped writers emits the header.
     */
    private static void configureResponseHeaders(HeadersConfigurer<HttpSecurity> headers) {
        headers.frameOptions(frame -> frame.disable())
                .addHeaderWriter(new DelegatingRequestMatcherHeaderWriter(
                        H2_CONSOLE,
                        new XFrameOptionsHeaderWriter(XFrameOptionsHeaderWriter.XFrameOptionsMode.SAMEORIGIN)))
                .addHeaderWriter(new DelegatingRequestMatcherHeaderWriter(
                        request -> !H2_CONSOLE.matches(request),
                        new XFrameOptionsHeaderWriter(XFrameOptionsHeaderWriter.XFrameOptionsMode.DENY)));
    }

    /**
     * Filter-chain denials are status-only by design: no error body is written and
     * {@code GlobalExceptionHandler} is not involved. See the class javadoc.
     */
    private static void configureExceptionHandling(ExceptionHandlingConfigurer<HttpSecurity> exceptionHandling) {
        exceptionHandling
                .authenticationEntryPoint((request, response, authException) ->
                        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED))
                .accessDeniedHandler((request, response, accessDeniedException) ->
                        response.setStatus(HttpServletResponse.SC_FORBIDDEN));
    }

    /**
     * Rule groups are applied in declaration order; Spring Security uses the first matching
     * matcher, so the narrower rules below must stay ahead of the broader ones they refine.
     */
    private static void configureAuthorization(
            AuthorizeHttpRequestsConfigurer<HttpSecurity>.AuthorizationManagerRequestMatcherRegistry auth) {
        permitPublicEndpoints(auth);
        requireVenueRoleForEventWrites(auth);
        permitPublicVenuePages(auth);
        requireVenueRoleForVenueArea(auth);
        permitOperationalEndpoints(auth);
        auth.anyRequest().authenticated();
    }

    /**
     * Everything anonymous callers may read or post. The auth namespace stays public because
     * unverified accounts are rejected by the service, never by a filter-chain rule.
     */
    private static void permitPublicEndpoints(
            AuthorizeHttpRequestsConfigurer<HttpSecurity>.AuthorizationManagerRequestMatcherRegistry auth) {
        auth.requestMatchers("/api/auth/**").permitAll()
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
                .requestMatchers(HttpMethod.GET, "/media/**").permitAll();
    }

    /**
     * The VENUE-only event surface. These rules only prove the caller is a VENUE; ownership (this
     * event belongs to this venue) is an EventService rule and stays there.
     */
    private static void requireVenueRoleForEventWrites(
            AuthorizeHttpRequestsConfigurer<HttpSecurity>.AuthorizationManagerRequestMatcherRegistry auth) {
        auth.requestMatchers(HttpMethod.POST, "/api/events").hasRole("VENUE")
                .requestMatchers(HttpMethod.POST, "/api/events/*/images").hasRole("VENUE")
                // Reorder is narrower than the wildcard below and uses PUT, so it cannot
                // shadow it: `/images/*` only ever matches DELETE.
                .requestMatchers(HttpMethod.PUT, "/api/events/*/images/order").hasRole("VENUE")
                .requestMatchers(HttpMethod.DELETE, "/api/events/*/images/*").hasRole("VENUE")
                // Both patterns are one path segment, so they cannot shadow the public
                // GET /api/events/* rule above or the image rules they follow.
                .requestMatchers(HttpMethod.PATCH, "/api/events/*").hasRole("VENUE")
                .requestMatchers(HttpMethod.DELETE, "/api/events/*").hasRole("VENUE");
    }

    /**
     * Public venue pages: one venue, and that venue's event list. {@code *} matches exactly one
     * segment, so {@code GET /api/venues} (the caller's own list) keeps the VENUE rule below.
     */
    private static void permitPublicVenuePages(
            AuthorizeHttpRequestsConfigurer<HttpSecurity>.AuthorizationManagerRequestMatcherRegistry auth) {
        auth.requestMatchers(HttpMethod.GET, "/api/venues/*/events").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/venues/*").permitAll();
    }

    /**
     * Every remaining venue endpoint (profile, own-events list, image upload/delete) is
     * VENUE-only. {@code hasRole("VENUE")} is correct here: the filter grants the authority from
     * {@code Role.getAuthority()}, which returns {@code "ROLE_VENUE"}, and {@code hasRole}
     * prefixes {@code ROLE_} for us.
     */
    private static void requireVenueRoleForVenueArea(
            AuthorizeHttpRequestsConfigurer<HttpSecurity>.AuthorizationManagerRequestMatcherRegistry auth) {
        auth.requestMatchers("/api/venues/**").hasRole("VENUE");
    }

    /** Local tooling and monitoring that do not belong to the API surface. */
    private static void permitOperationalEndpoints(
            AuthorizeHttpRequestsConfigurer<HttpSecurity>.AuthorizationManagerRequestMatcherRegistry auth) {
        auth.requestMatchers("/h2-console/**").permitAll()
                // Public liveness probe for nginx/uptime monitoring; only the health
                // endpoint is exposed (management.endpoints.web.exposure.include).
                .requestMatchers(HttpMethod.GET, "/actuator/health").permitAll();
    }

    /**
     * Registers the JWT filter with the servlet container disabled so it runs only once, as part of
     * the Spring Security chain and never as a second standalone servlet filter.
     */
    @Bean
    public FilterRegistrationBean<JwtAuthenticationFilter> jwtAuthenticationFilterRegistration(
            JwtAuthenticationFilter filter) {
        FilterRegistrationBean<JwtAuthenticationFilter> registration = new FilterRegistrationBean<>(filter);
        registration.setEnabled(false);
        return registration;
    }

    @Bean
    public PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
