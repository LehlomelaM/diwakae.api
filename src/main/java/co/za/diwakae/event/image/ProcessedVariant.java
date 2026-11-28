package co.za.diwakae.event.image;

/**
 * One encoded JPEG variant. {@code width}/{@code height} are the actual dimensions of {@code data}.
 */
public record ProcessedVariant(String size, int width, int height, byte[] data) {
}
