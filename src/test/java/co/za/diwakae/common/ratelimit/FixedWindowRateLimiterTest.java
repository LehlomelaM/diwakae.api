package co.za.diwakae.common.ratelimit;

import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class FixedWindowRateLimiterTest {

    private static final Instant START = Instant.parse("2026-01-01T10:00:00Z");

    @Test
    void tryAcquire_allowsUpToTheLimitThenRefuses() {
        FixedWindowRateLimiter limiter =
                new FixedWindowRateLimiter(2, Duration.ofMinutes(1), 10, Clock.fixed(START, ZoneOffset.UTC));

        assertThat(limiter.tryAcquire("login:203.0.113.7")).isTrue();
        assertThat(limiter.tryAcquire("login:203.0.113.7")).isTrue();
        assertThat(limiter.tryAcquire("login:203.0.113.7")).isFalse();
    }

    @Test
    void tryAcquire_allowsAgainOnceTheWindowHasExpired() {
        MutableClock clock = new MutableClock(START);
        FixedWindowRateLimiter limiter =
                new FixedWindowRateLimiter(1, Duration.ofSeconds(30), 10, clock);

        assertThat(limiter.tryAcquire("login:203.0.113.7")).isTrue();
        assertThat(limiter.tryAcquire("login:203.0.113.7")).isFalse();

        clock.advance(Duration.ofSeconds(30));

        assertThat(limiter.tryAcquire("login:203.0.113.7")).isTrue();
    }

    @Test
    void tryAcquire_treatsNullAndBlankKeysAsOneSharedWindow() {
        FixedWindowRateLimiter limiter =
                new FixedWindowRateLimiter(1, Duration.ofMinutes(1), 10, Clock.fixed(START, ZoneOffset.UTC));

        assertThat(limiter.tryAcquire(null)).isTrue();
        assertThat(limiter.tryAcquire("   ")).isFalse();
        assertThat(limiter.tryAcquire("")).isFalse();
        assertThat(limiter.trackedKeys()).isEqualTo(1);
    }

    @Test
    void tryAcquire_keepsTheTrackedKeyCountAtOrBelowTheCap() {
        int tinyCap = 3;
        FixedWindowRateLimiter limiter =
                new FixedWindowRateLimiter(1, Duration.ofMinutes(1), tinyCap, Clock.fixed(START, ZoneOffset.UTC));

        for (int attempt = 0; attempt < tinyCap + 2; attempt++) {
            limiter.tryAcquire("login:198.51.100." + attempt);
        }

        assertThat(limiter.trackedKeys()).isEqualTo(tinyCap);
    }

    @Test
    void constructor_rejectsANonPositiveLimit() {
        assertThatThrownBy(() -> new FixedWindowRateLimiter(0, Duration.ofMinutes(1)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("maxRequests must be >= 1");
    }

    @Test
    void constructor_rejectsANonPositiveWindow() {
        assertThatThrownBy(() -> new FixedWindowRateLimiter(1, Duration.ZERO))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("window must be positive");
    }

    /**
     * Small mutable clock so the window can be advanced without sleeping or mocking a framework
     * type. Only what the limiter reads is implemented.
     */
    private static final class MutableClock extends Clock {

        private final ZoneId zone = ZoneOffset.UTC;
        private Instant instant;

        private MutableClock(Instant instant) {
            this.instant = instant;
        }

        private void advance(Duration duration) {
            instant = instant.plus(duration);
        }

        @Override
        public ZoneId getZone() {
            return zone;
        }

        @Override
        public Clock withZone(ZoneId zone) {
            return this;
        }

        @Override
        public Instant instant() {
            return instant;
        }
    }
}
