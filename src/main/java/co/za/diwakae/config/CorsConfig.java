package co.za.diwakae.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;
import java.util.Objects;

/**
 * The browser CORS policy, kept out of {@link SecurityConfig} because the allow-list changes for
 * a different reason than the authorization rules do.
 *
 * <p>{@code app.cors.allowed-origins} is the exact origin allow-list used everywhere,
 * production included. {@code app.cors.allowed-origin-patterns} is empty by default and is only
 * populated by {@code application-dev.properties} (profile {@code dev}), where it adds
 * {@code http://localhost:*} so the Vite dev server can use any local port. Patterns are never
 * {@code "*"}.
 *
 * <p>Spring Security picks the {@link UrlBasedCorsConfigurationSource} bean up automatically and
 * wires it into the chain via {@code .cors(Customizer.withDefaults())}; no {@code CorsFilter}
 * servlet bean is registered (that would run CORS twice).
 */
@Configuration
public class CorsConfig {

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
        // Fail at the boundary with a clear message instead of with an obscure NPE later in
        // CorsConfiguration when a property is missing or mis-bound.
        List<String> origins = List.copyOf(
                Objects.requireNonNull(allowedOrigins, "allowedOrigins must not be null"));
        List<String> originPatterns = List.copyOf(
                Objects.requireNonNull(allowedOriginPatterns, "allowedOriginPatterns must not be null"));

        CorsConfiguration configuration = new CorsConfiguration();
        configuration.setAllowedOrigins(origins);
        if (!originPatterns.isEmpty()) {
            configuration.setAllowedOriginPatterns(originPatterns);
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
}
