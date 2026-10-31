package co.za.diwakae.event;

import java.util.Objects;

/**
 * The public slice of a venue page that an event card needs.
 *
 * <p>{@code imageUrl} is never {@code null}. The empty string {@link #NO_IMAGE} means the venue
 * page has no image. A {@code null} passed to the canonical constructor by an older caller is
 * normalised to {@link #NO_IMAGE} so a missing image cannot leak into the event mapper as a null.
 * New callers should use {@link #NO_IMAGE} explicitly.</p>
 *
 * @param name     the profile's {@code venue_name}, never the account email or contact person
 * @param imageUrl relative URL of the profile's position-1 image at card width, or
 *                 {@link #NO_IMAGE} when the venue has not uploaded one
 */
public record VenueSummary(String name, String imageUrl) {

    /** Sentinel for "this venue page has no image". Never a {@code null} URL. */
    public static final String NO_IMAGE = "";

    public VenueSummary {
        name = Objects.requireNonNull(name, "name");
        imageUrl = imageUrl == null ? NO_IMAGE : imageUrl;
    }

    public boolean hasImage() {
        return !imageUrl.isEmpty();
    }
}
