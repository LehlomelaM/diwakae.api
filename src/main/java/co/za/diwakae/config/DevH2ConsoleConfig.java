package co.za.diwakae.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;

/**
 * The development-only security chain for the H2 console at {@code /h2-console/**}.
 *
 * <p>This class has one reason to change: how the local database console is reached during
 * development. It exists so the live policy in {@link SecurityConfig} carries no console rule at
 * all; a production build never defines this chain, because the {@code dev} profile is the only
 * place it is active.
 *
 * <p>{@code @Order(HIGHEST_PRECEDENCE)} matters: {@link SecurityFilterChain} beans are consulted in
 * order and the first chain whose {@code securityMatcher} matches wins. The main chain has no
 * matcher and would otherwise answer {@code /h2-console/**} with 401.
 *
 * <p>The chain is deliberately minimal: it permits the path, restores {@code X-Frame-Options:
 * SAMEORIGIN} (the console renders itself inside a frame), and carries no JWT filter — the console
 * has its own connection form and authenticates against the H2 database, never against the API.
 *
 * <p>CSRF is disabled for this chain only. The console posts its own forms and never sends the
 * token Spring Security expects, so leaving protection on would break every console action while
 * protecting nothing: the path is unauthenticated by definition in dev, and the chain does not
 * exist in any other profile. No {@code com.h2database} or Boot console type is referenced here;
 * matching is by path only, because the H2 driver is a {@code runtimeOnly} dependency.
 */
@Configuration(proxyBeanMethods = false)
@Profile("dev")
@Order(Ordered.HIGHEST_PRECEDENCE)
public class DevH2ConsoleConfig {

    private static final String H2_CONSOLE_PATH = "/h2-console/**";

    @Bean
    @Order(Ordered.HIGHEST_PRECEDENCE)
    SecurityFilterChain h2ConsoleSecurityFilterChain(HttpSecurity http) throws Exception {
        return http
                .securityMatcher(H2_CONSOLE_PATH)
                .authorizeHttpRequests(auth -> auth.anyRequest().permitAll())
                .csrf(csrf -> csrf.disable())
                .headers(headers -> headers.frameOptions(frame -> frame.sameOrigin()))
                .build();
    }
}
