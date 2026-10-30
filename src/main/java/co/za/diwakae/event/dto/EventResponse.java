package co.za.diwakae.event.dto;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * Public event view. Carries only public venue data: the account id, the account email, the public
 * name and the profile image. Contact person, phone, address and the password hash never leave the
 * venue feature.
 *
 * <p>{@code venueName} is the venue profile's public name when the profile is available, otherwise
 * the account's own name. {@code venueImageUrl} is the profile's position-1 image in card width, or
 * {@code null} when the venue has no image.</p>
 */
public record EventResponse(
        Long id,
        String title,
        String description,
        OffsetDateTime eventDate,
        Long cityId,
        String cityName,
        Long venueId,
        String venueEmail,
        String venueName,
        String venueImageUrl,
        List<EventGenreResponse> genres,
        EventGenreResponse mainGenre,
        List<EventImageResponse> images) {
}
