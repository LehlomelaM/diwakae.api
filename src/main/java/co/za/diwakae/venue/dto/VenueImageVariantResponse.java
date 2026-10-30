package co.za.diwakae.venue.dto;

public record VenueImageVariantResponse(
        String size,
        String url,
        int width,
        int height) {
}
