package co.za.diwakae.event.dto;

public record ImageVariantResponse(
        String size,
        String url,
        int width,
        int height) {
}
