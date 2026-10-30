package co.za.diwakae.contact;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Cheap in-process, fixed-window limiter for the public contact form. It is a second line behind
 * nginx's {@code limit_req}; both are needed because nginx protects the edge while this protects
 * the application even when it is reached directly.
 *
 * <p>State is per process and lost on restart, which is acceptable for abuse damping. Keys are
 * client IPs; the map is bounded by dropping expired windows once it grows past
 * {@value #MAX_TRACKED_KEYS}. No runtime dependency is added.</p>
 */
@Component
public class ContactRateLimiter {

    static final int MAX_TRACKED_KEYS = 10_000;

    private static final String KEY_UNKNOWN = "unknown";

    private final Map<String, Window> windows = new ConcurrentHashMap<>();
    private final int maxRequests;
    private final Duration windowLength;

    public ContactRateLimiter(
            @Value("${app.contact.rate-limit.max-requests:5}") int maxRequests,
            @Value("${app.contact.rate-limit.window-seconds:3600}") long windowSeconds) {
        if (maxRequests < 1) {
            throw new IllegalArgumentException("app.contact.rate-limit.max-requests must be >= 1");
        }
        if (windowSeconds < 1) {
            throw new IllegalArgumentException("app.contact.rate-limit.window-seconds must be >= 1");
        }
        this.maxRequests = maxRequests;
        this.windowLength = Duration.ofSeconds(windowSeconds);
    }

    /**
     * Counts one attempt for the caller.
     *
     * @return {@code true} when the attempt is within the current window, {@code false} when the
     *         caller has used its allowance
     */
    public boolean tryAcquire(String clientKey) {
        String key = clientKey == null || clientKey.isBlank() ? KEY_UNKNOWN : clientKey;
        Instant now = Instant.now();
        dropExpiredWhenCrowded(now);

        Window updated = windows.compute(key, (ignored, current) ->
                current == null || current.expiredAt(now, windowLength)
                        ? new Window(now, 1)
                        : new Window(current.start(), current.count() + 1));

        return updated.count() <= maxRequests;
    }

    private void dropExpiredWhenCrowded(Instant now) {
        if (windows.size() <= MAX_TRACKED_KEYS) {
            return;
        }
        windows.entrySet().removeIf(entry -> entry.getValue().expiredAt(now, windowLength));
    }

    private record Window(Instant start, int count) {

        private Window {
            Objects.requireNonNull(start, "start must not be null");
        }

        boolean expiredAt(Instant now, Duration length) {
            return !now.isBefore(start.plus(length));
        }
    }
}
