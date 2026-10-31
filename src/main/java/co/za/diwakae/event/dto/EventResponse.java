package co.za.diwakae.event.dto;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * Public event view. {@code venueId} is the venue page id ({@code venue_profiles.id}), not the
 * owning account id; an account may own several venue pages. The account email is deliberately
 * absent: with several venues per account it would disclose the owner's personal address.
 *
 * <p>{@code venueName} is the venue profile's public name. It is {@code null} only when no venue
 * summary is available (for example when the venue feature publishes no provider).
 * {@code venueImageUrl} is the profile's position-1 image in card width, or {@code null} when the
 * venue has no image.</p>
 */
public record EventResponse(
        Long id,
        String title,
        String description,
        OffsetDateTime eventDate,
        Long cityId,
        String cityName,
        Long venueId,
        String venueName,
        String venueImageUrl,
        List<EventGenreResponse> genres,
        EventGenreResponse mainGenre,
        List<EventImageResponse> images) {
}
