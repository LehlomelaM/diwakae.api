package co.za.diwakae.auth;

import co.za.diwakae.common.ratelimit.FixedWindowRateLimiter;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

/**
 * Declares the abuse-damping policies for the public auth endpoints. Every value has a safe default
 * so a deployment that sets nothing still gets protected, and an invalid explicit value fails the
 * boot instead of silently disabling the limit.
 *
 * <p>{@link FixedWindowRateLimiter} is a plain object, so each policy needs its own bean; the
 * policies are named by purpose and consumed together by {@link AuthRateLimits}. The reason to
 * change this class is a change to a limit or its window.</p>
 */
@Configuration
public class AuthRateLimitConfig {

    @Bean
    public FixedWindowRateLimiter loginIpRateLimiter(
            @Value("${app.auth.rate-limit.login.ip.max-requests:10}") int maxRequests,
            @Value("${app.auth.rate-limit.login.ip.window-seconds:60}") long windowSeconds) {
        return limiter(maxRequests, windowSeconds);
    }

    @Bean
    public FixedWindowRateLimiter loginEmailRateLimiter(
            @Value("${app.auth.rate-limit.login.email.max-requests:10}") int maxRequests,
            @Value("${app.auth.rate-limit.login.email.window-seconds:900}") long windowSeconds) {
        return limiter(maxRequests, windowSeconds);
    }

    @Bean
    public FixedWindowRateLimiter registerIpRateLimiter(
            @Value("${app.auth.rate-limit.register.ip.max-requests:5}") int maxRequests,
            @Value("${app.auth.rate-limit.register.ip.window-seconds:60}") long windowSeconds) {
        return limiter(maxRequests, windowSeconds);
    }

    @Bean
    public FixedWindowRateLimiter resendIpRateLimiter(
            @Value("${app.auth.rate-limit.resend.ip.max-requests:5}") int maxRequests,
            @Value("${app.auth.rate-limit.resend.ip.window-seconds:900}") long windowSeconds) {
        return limiter(maxRequests, windowSeconds);
    }

    @Bean
    public FixedWindowRateLimiter resendEmailRateLimiter(
            @Value("${app.auth.rate-limit.resend.email.max-requests:3}") int maxRequests,
            @Value("${app.auth.rate-limit.resend.email.window-seconds:900}") long windowSeconds) {
        return limiter(maxRequests, windowSeconds);
    }

    /**
     * One resend per address per ten minutes. A resend cancels every older verification token, so
     * this is the minimum gap between cancels for one address.
     */
    @Bean
    public FixedWindowRateLimiter resendEmailGapRateLimiter(
            @Value("${app.auth.rate-limit.resend.email-gap.max-requests:1}") int maxRequests,
            @Value("${app.auth.rate-limit.resend.email-gap.window-seconds:600}") long windowSeconds) {
        return limiter(maxRequests, windowSeconds);
    }

    private static FixedWindowRateLimiter limiter(int maxRequests, long windowSeconds) {
        return new FixedWindowRateLimiter(maxRequests, Duration.ofSeconds(windowSeconds));
    }
}
