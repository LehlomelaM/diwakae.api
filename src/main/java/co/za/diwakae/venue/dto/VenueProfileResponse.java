package co.za.diwakae.venue.dto;

import java.util.List;

/**
 * Public-safe venue profile. It never contains the account email, password hash or owner id.
 */
public record VenueProfileResponse(
        Long id,
        String venueName,
        String contactPerson,
        String phone,
        String streetAddress,
        String suburb,
        String postalCode,
        String venueType,
        String description,
        List<VenueImageResponse> images) {
}
