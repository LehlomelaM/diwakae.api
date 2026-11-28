package co.za.diwakae.auth;

import java.time.Instant;
import java.util.Date;
import java.util.Objects;

/**
 * The one place in the auth feature that converts an {@link Instant} to the legacy
 * {@link Date} value the JJWT builder still accepts.
 *
 * <p>The rest of the class keeps {@link Instant} end to end. JJWT's token format stores
 * {@code iat}/{@code exp} as numeric seconds, so the conversion is a pure adapter and does not
 * change the bytes on the wire. Isolating it here means the rule "no {@code java.util.Date} in
 * application code" is broken in exactly one justified spot, and can be deleted in one file when
 * JJWT accepts a temporal type.</p>
 */
final class JwtClaimTimes {

    private JwtClaimTimes() {
    }

    /** The {@code iat} value for a token issued at {@code issuedAt}. */
    static Date issuedAt(Instant issuedAt) {
        return Date.from(Objects.requireNonNull(issuedAt, "issuedAt"));
    }

    /** The {@code exp} value for a token expiring at {@code expiration}. */
    static Date expiration(Instant expiration) {
        return Date.from(Objects.requireNonNull(expiration, "expiration"));
    }
}
