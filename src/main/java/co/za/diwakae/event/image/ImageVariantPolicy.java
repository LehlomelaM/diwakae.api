package co.za.diwakae.event.image;

import java.util.ArrayList;
import java.util.List;

/**
 * The single source of truth for the event-image variant widths and labels.
 *
 * <p>Standard targets are 480 ({@code card}), 960 ({@code medium}) and 1600 ({@code large}) px.
 * A target wider than the source is never emitted (no upscaling); a source narrower than 480 px
 * gets one {@code card} variant at its own width. The mapping from an {@code EventImage} row back
 * to response variants uses these same rules, so stored and reported dimensions always agree.</p>
 */
public final class ImageVariantPolicy {

    public static final int CARD_WIDTH = 480;
    public static final int MEDIUM_WIDTH = 960;
    public static final int LARGE_WIDTH = 1600;

    private ImageVariantPolicy() {
    }

    public static List<VariantSpec> specs(int sourceWidth, int sourceHeight) {
        if (sourceWidth < CARD_WIDTH) {
            return List.of(new VariantSpec("card", sourceWidth, sourceHeight));
        }

        List<VariantSpec> specs = new ArrayList<>(3);
        specs.add(new VariantSpec("card", CARD_WIDTH, heightFor(sourceWidth, sourceHeight, CARD_WIDTH)));
        if (sourceWidth >= MEDIUM_WIDTH) {
            specs.add(new VariantSpec("medium", MEDIUM_WIDTH, heightFor(sourceWidth, sourceHeight, MEDIUM_WIDTH)));
        }
        if (sourceWidth >= LARGE_WIDTH) {
            specs.add(new VariantSpec("large", LARGE_WIDTH, heightFor(sourceWidth, sourceHeight, LARGE_WIDTH)));
        }
        return List.copyOf(specs);
    }

    public static int heightFor(int sourceWidth, int sourceHeight, int targetWidth) {
        if (targetWidth == sourceWidth) {
            return sourceHeight;
        }
        return Math.max(1, (int) Math.round((double) sourceHeight * targetWidth / sourceWidth));
    }

    public record VariantSpec(String size, int width, int height) {
    }
}
