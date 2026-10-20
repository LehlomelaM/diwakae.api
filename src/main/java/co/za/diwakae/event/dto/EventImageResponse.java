package co.za.diwakae.event.dto;

import java.util.List;

/**
 * One venue-owned event image. {@code width}/{@code height} are the oriented source dimensions
 * (after EXIF orientation is applied); each entry in {@code variants} records the actual
 * dimensions of its JPEG file.
 */
public record EventImageResponse(
        Long id,
        int position,
        int width,
        int height,
        List<ImageVariantResponse> variants) {
}
