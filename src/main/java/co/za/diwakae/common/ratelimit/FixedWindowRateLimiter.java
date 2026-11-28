package co.za.diwakae.common.ratelimit;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Comparator;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Cheap in-process, fixed-window attempt limiter. Callers create and own an instance and configure
 * it with their own limit and window; this class carries no Spring annotations and holds no
 * feature-specific knowledge.
 *
 * <p>Each key gets a window starting at its first attempt. Attempts within
 * {@code maxRequests} inside that window return {@code true}; later attempts return {@code false}
 * until the window expires and the next attempt opens a fresh one.</p>
 *
 * <p>What it does <em>not</em> do:</p>
 * <ul>
 *   <li>State is per process and lost on restart, and is not shared between instances. It is abuse
 *       damping, not an audit trail.</li>
 *   <li>The key map is bounded at {@value #MAX_TRACKED_KEYS}. The bound is a memory guard, not a
 *       per-identity guarantee: when the map is full and every window is live, the oldest window is
 *       evicted and that caller's window resets.</li>
 *   <li>It does not log keys, so it cannot tell you which caller was refused.</li>
 * </ul>
 *
 * <p>Expiry is tested against the instant read from the injected {@link Clock}, so tests can supply
 * a fixed or offset clock instead of sleeping. This mirrors {@code ErrorResponseFactory}'s clock
 * seam; the contact form's limiter predates it and reads {@link Instant#now()} directly.</p>
 */
public class FixedWindowRateLimiter {

    static final int MAX_TRACKED_KEYS = 10_000;

    private static final String KEY_UNKNOWN = "unknown";

    private final Map<String, Window> windows = new ConcurrentHashMap<>();
    private final int maxRequests;
    private final Duration windowLength;
    private final int maxTrackedKeys;
    private final Clock clock;

    /**
     * Production constructor.
     *
     * @param maxRequests attempts allowed per key per window; must be at least one
     * @param window      length of the fixed window; must be positive
     * @throws IllegalArgumentException when either value is not positive
     */
    public FixedWindowRateLimiter(int maxRequests, Duration window) {
        this(maxRequests, window, MAX_TRACKED_KEYS, Clock.systemUTC());
    }

    /**
     * Test seam: narrows the tracked-key cap so the memory bound can be checked without inserting
     * ten thousand entries, and supplies the clock so expiry can be checked without sleeping. Not
     * intended for production callers, which use the two-argument constructor.
     */
    FixedWindowRateLimiter(int maxRequests, Duration window, int maxTrackedKeys, Clock clock) {
        if (maxRequests < 1) {
            throw new IllegalArgumentException("maxRequests must be >= 1");
        }
        Objects.requireNonNull(window, "window");
        if (!window.isPositive()) {
            throw new IllegalArgumentException("window must be positive");
        }
        if (maxTrackedKeys < 1) {
            throw new IllegalArgumentException("maxTrackedKeys must be >= 1");
        }
        this.maxRequests = maxRequests;
        this.windowLength = window;
        this.maxTrackedKeys = maxTrackedKeys;
        this.clock = Objects.requireNonNull(clock, "clock");
    }

    /**
     * Counts one attempt for the key.
     *
     * @param key caller identity such as an IP address or username; a {@code null} or blank key
     *            falls back to one shared bucket because the caller may have no identity
     * @return {@code true} when the attempt is within the current window, {@code false} when the
     *         key has used its allowance
     */
    public boolean tryAcquire(String key) {
        String trackedKey = key == null || key.isBlank() ? KEY_UNKNOWN : key;
        Instant now = Instant.now(clock);
        ensureRoomFor(trackedKey, now);

        Window updated = windows.compute(trackedKey, (ignored, current) ->
                current == null || current.expiredAt(now, windowLength)
                        ? new Window(now, 1)
                        : new Window(current.start(), current.count() + 1));

        return updated.count() <= maxRequests;
    }

    /**
     * Makes space <em>before</em> the new key is inserted, so a burst of distinct keys cannot push
     * the map past {@value #MAX_TRACKED_KEYS}. Expired windows go first; if every tracked window is
     * still live, the oldest one is evicted and that key's window resets.
     */
    private void ensureRoomFor(String incomingKey, Instant now) {
        if (windows.size() < maxTrackedKeys || windows.containsKey(incomingKey)) {
            return;
        }
        windows.entrySet().removeIf(entry -> entry.getValue().expiredAt(now, windowLength));
        if (windows.size() < maxTrackedKeys) {
            return;
        }
        windows.entrySet().stream()
                .min(Comparator.comparing(entry -> entry.getValue().start()))
                .ifPresent(entry -> windows.remove(entry.getKey()));
    }

    int trackedKeys() {
        return windows.size();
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
