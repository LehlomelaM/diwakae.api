package co.za.diwakae.config;

import org.junit.jupiter.api.Test;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Focused unit tests for the CORS source factory: the {@code dev} profile adds a localhost origin
 * pattern, while the production-style configuration keeps exact origins only and never a wildcard.
 */
class CorsConfigurationTest {

    private static CorsConfiguration configFor(List<String> allowedOrigins, List<String> allowedOriginPatterns) {
        UrlBasedCorsConfigurationSource source =
                SecurityConfig.buildCorsConfigurationSource(allowedOrigins, allowedOriginPatterns);
        return source.getCorsConfigurations().get("/**");
    }

    @Test
    void devPatterns_allowLocalhostOnAnyPort_andEchoTheConcreteOrigin() {
        CorsConfiguration configuration =
                configFor(List.of("http://localhost:5173"), List.of("http://localhost:*"));

        assertThat(configuration.checkOrigin("http://localhost:54321")).isEqualTo("http://localhost:54321");
        assertThat(configuration.checkOrigin("http://localhost:5173")).isEqualTo("http://localhost:5173");
        assertThat(configuration.getAllowedOrigins()).doesNotContain("*");
    }

    @Test
    void productionStyle_exactOriginsOnly_hasNoPatternsAndNoWildcard() {
        CorsConfiguration configuration = configFor(List.of("https://app.diwakae.co.za"), List.of());

        assertThat(configuration.getAllowedOrigins()).containsExactly("https://app.diwakae.co.za");
        assertThat(configuration.getAllowedOriginPatterns()).isNullOrEmpty();
        assertThat(configuration.checkOrigin("https://app.diwakae.co.za")).isEqualTo("https://app.diwakae.co.za");
        assertThat(configuration.checkOrigin("http://localhost:54321")).isNull();
    }

    @Test
    void devPatterns_areLocalhostScoped_notAWildcard() {
        CorsConfiguration configuration =
                configFor(List.of("http://localhost:5173"), List.of("http://localhost:*"));

        assertThat(configuration.getAllowedOriginPatterns())
                .containsExactly("http://localhost:*")
                .doesNotContain("*");
    }

    @Test
    void allowedMethods_includePutForImageReordering() {
        CorsConfiguration configuration =
                configFor(List.of("http://localhost:5173"), List.of());

        assertThat(configuration.getAllowedMethods())
                .containsExactly("GET", "POST", "PATCH", "PUT", "DELETE");
    }
}
