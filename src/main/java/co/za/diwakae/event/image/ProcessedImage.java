package co.za.diwakae.event.image;

import java.util.List;

/**
 * Fully processed upload: the oriented source dimensions plus the encoded JPEG variants. Nothing
 * has been written to disk yet, so a processing failure cannot leave partial files behind.
 */
public record ProcessedImage(int width, int height, List<ProcessedVariant> variants) {
}
