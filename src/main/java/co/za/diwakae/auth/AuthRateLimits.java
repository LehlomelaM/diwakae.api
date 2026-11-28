package co.za.diwakae.auth;

import co.za.diwakae.common.exception.RateLimitExceededException;
import co.za.diwakae.common.ratelimit.FixedWindowRateLimiter;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import java.util.Locale;
import java.util.Objects;

/**
 * Applies the auth abuse policies in one place so {@link AuthService} keeps sequencing accounts,
 * credentials and mail instead of knowing which limiter runs when.
 *
 * <p>Every refusal throws {@link RateLimitExceededException} with a message that names neither the
 * address nor the limit. Email keys are trimmed and lowercased exactly like the account seam, so
 * {@code Bob@Example.com} and {@code bob@example.com} share one bucket. The reason to change this
 * class is a change to which policies guard an auth action.</p>
 */
@Component
public class AuthRateLimits {

    private static final String LOGIN_MESSAGE = "Too many sign-in attempts; try again later";
    private static final String REGISTER_MESSAGE = "Too many sign-up attempts; try again later";
    private static final String RESEND_MESSAGE = "Too many verification email requests; try again later";

    private final FixedWindowRateLimiter loginByIp;
    private final FixedWindowRateLimiter loginByEmail;
    private final FixedWindowRateLimiter registerByIp;
    private final FixedWindowRateLimiter resendByIp;
    private final FixedWindowRateLimiter resendByEmail;
    private final FixedWindowRateLimiter resendEmailGap;

    public AuthRateLimits(
            @Qualifier("loginIpRateLimiter") FixedWindowRateLimiter loginByIp,
            @Qualifier("loginEmailRateLimiter") FixedWindowRateLimiter loginByEmail,
            @Qualifier("registerIpRateLimiter") FixedWindowRateLimiter registerByIp,
            @Qualifier("resendIpRateLimiter") FixedWindowRateLimiter resendByIp,
            @Qualifier("resendEmailRateLimiter") FixedWindowRateLimiter resendByEmail,
            @Qualifier("resendEmailGapRateLimiter") FixedWindowRateLimiter resendEmailGap) {
        this.loginByIp = Objects.requireNonNull(loginByIp, "loginByIp");
        this.loginByEmail = Objects.requireNonNull(loginByEmail, "loginByEmail");
        this.registerByIp = Objects.requireNonNull(registerByIp, "registerByIp");
        this.resendByIp = Objects.requireNonNull(resendByIp, "resendByIp");
        this.resendByEmail = Objects.requireNonNull(resendByEmail, "resendByEmail");
        this.resendEmailGap = Objects.requireNonNull(resendEmailGap, "resendEmailGap");
    }

    /** Counts one sign-in attempt against the client IP and the submitted address. */
    public void requireLoginAllowed(String clientIp, String email) {
        if (!loginByIp.tryAcquire(clientIp)) {
            throw new RateLimitExceededException(LOGIN_MESSAGE);
        }
        if (!loginByEmail.tryAcquire(normalizeEmail(email))) {
            throw new RateLimitExceededException(LOGIN_MESSAGE);
        }
    }

    /** Counts one sign-up attempt against the client IP. */
    public void requireRegisterAllowed(String clientIp) {
        if (!registerByIp.tryAcquire(clientIp)) {
            throw new RateLimitExceededException(REGISTER_MESSAGE);
        }
    }

    /**
     * Counts one resend attempt against the client IP and the submitted address, and enforces the
     * gap between resends that cancel the previous verification token. The address is checked
     * before any lookup so an unknown and an existing address are treated the same way.
     */
    public void requireResendAllowed(String clientIp, String email) {
        String normalizedEmail = normalizeEmail(email);
        if (!resendByIp.tryAcquire(clientIp)) {
            throw new RateLimitExceededException(RESEND_MESSAGE);
        }
        if (!resendByEmail.tryAcquire(normalizedEmail)) {
            throw new RateLimitExceededException(RESEND_MESSAGE);
        }
        if (!resendEmailGap.tryAcquire(normalizedEmail)) {
            throw new RateLimitExceededException(RESEND_MESSAGE);
        }
    }

    private static String normalizeEmail(String email) {
        return Objects.requireNonNull(email, "email").trim().toLowerCase(Locale.ROOT);
    }
}
