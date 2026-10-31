package co.za.diwakae.contact;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class ContactRateLimiterTest {

    @Test
    void tryAcquire_allowsUpToTheConfiguredMaximum() {
        ContactRateLimiter limiter = new ContactRateLimiter(2, 3600);

        assertThat(limiter.tryAcquire("203.0.113.7")).isTrue();
        assertThat(limiter.tryAcquire("203.0.113.7")).isTrue();
    }

    @Test
    void tryAcquire_rejectsTheRequestAfterTheMaximum() {
        ContactRateLimiter limiter = new ContactRateLimiter(1, 3600);
        limiter.tryAcquire("203.0.113.7");

        assertThat(limiter.tryAcquire("203.0.113.7")).isFalse();
    }

    @Test
    void tryAcquire_countsEachKeyIndependently() {
        ContactRateLimiter limiter = new ContactRateLimiter(1, 3600);
        limiter.tryAcquire("203.0.113.7");

        assertThat(limiter.tryAcquire("203.0.113.8")).isTrue();
    }

    @Test
    void tryAcquire_treatsABlankKeyAsOneBucket() {
        ContactRateLimiter limiter = new ContactRateLimiter(1, 3600);
        limiter.tryAcquire("");

        assertThat(limiter.tryAcquire(null)).isFalse();
    }

    @Test
    void tryAcquire_keepsTheTrackedKeyCountAtOrBelowTheCap() {
        ContactRateLimiter limiter = new ContactRateLimiter(1, 3600);

        for (int attempt = 0; attempt <= ContactRateLimiter.MAX_TRACKED_KEYS; attempt++) {
            limiter.tryAcquire("198.51.100." + attempt);
        }

        assertThat(limiter.trackedKeys())
                .isLessThanOrEqualTo(ContactRateLimiter.MAX_TRACKED_KEYS);
    }
}
