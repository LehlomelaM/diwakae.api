package co.za.diwakae.venue.dto;

import co.za.diwakae.venue.VenueType;
import jakarta.validation.constraints.Size;

/**
 * Partial update of a venue profile. Every field is optional: an absent JSON field means "leave the
 * current value unchanged". Fields that are present are validated; a present required field must
 * not be blank. There is no owner id in this record: the profile is always resolved from the
 * authenticated principal.
 * <p>
 * {@code description} is capped at 5000 characters, the same cap as the contact message and the
 * event description.
 */
public record VenueProfileRequest(
        @Size(max = 255) String venueName,
        @Size(max = 255) String contactPerson,
        @Size(max = 64) String phone,
        @Size(max = 255) String streetAddress,
        @Size(max = 255) String suburb,
        @Size(max = 16) String postalCode,
        VenueType venueType,
        @Size(max = 5000, message = "must be at most 5000 characters") String description) {
}
