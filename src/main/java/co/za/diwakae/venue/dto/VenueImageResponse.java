package co.za.diwakae.venue.dto;

import java.util.List;

/**
 * One venue-profile image. {@code width}/{@code height} are the oriented source dimensions; each
 * variant records the actual dimensions of its stored JPEG file.
 */
public record VenueImageResponse(
        Long id,
        int position,
        int width,
        int height,
        List<VenueImageVariantResponse> variants) {
}
