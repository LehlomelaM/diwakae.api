package co.za.diwakae.venue.dto;

import co.za.diwakae.venue.VenueType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Creation of one venue page for the authenticated account. Only {@code venueName} is required;
 * the other fields may be omitted and are filled with safe defaults until the venue edits them.
 * There is no owner id here: the owner always comes from the authenticated principal.
 */
public record VenueCreateRequest(
        @NotBlank @Size(max = 255) String venueName,
        @Size(max = 255) String contactPerson,
        @Size(max = 64) String phone,
        @Size(max = 255) String streetAddress,
        @Size(max = 255) String suburb,
        @Size(max = 16) String postalCode,
        VenueType venueType,
        String description) {
}
