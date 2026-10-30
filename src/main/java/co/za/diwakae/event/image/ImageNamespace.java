package co.za.diwakae.event.image;

import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * The closed set of owner namespaces an image key may live under.
 *
 * <p>Keys are always {@code <prefix>/<numeric owner id>/<uuid>}. The enum is the single source of
 * truth for the prefixes: {@link LocalImageStorage} builds keys from it and validates every incoming
 * key against the alternation of the same values, so adding a namespace here widens the whitelist in
 * exactly one place.</p>
 *
 * <ul>
 *   <li>{@link #EVENTS} - {@code events/{eventId}/{uuid}}, written by the event feature.</li>
 *   <li>{@link #VENUES} - {@code venues/{profileId}/{uuid}}, written by the venue feature through the
 *       same storage pipeline.</li>
 * </ul>
 */
public enum ImageNamespace {

    EVENTS("events"),
    VENUES("venues");

    private final String prefix;

    ImageNamespace(String prefix) {
        this.prefix = prefix;
    }

    public String prefix() {
        return prefix;
    }

    /** Regex alternation of every allowed prefix, already grouped for embedding in a pattern. */
    static String prefixPattern() {
        return Stream.of(values())
                .map(ImageNamespace::prefix)
                .collect(Collectors.joining("|", "(?:", ")"));
    }
}
