package co.za.diwakae.event;

/**
 * The public slice of a venue profile that an event card needs.
 *
 * @param name     the profile's {@code venue_name}, never the account email or contact person
 * @param imageUrl relative URL of the profile's position-1 image, or {@code null} when the venue has
 *                 not uploaded one
 */
public record VenueSummary(String name, String imageUrl) {
}
