package co.za.diwakae.event.image;

import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.util.Arrays;

/**
 * The closed set of EXIF orientation values and the transform each one describes.
 *
 * <p>A file without usable EXIF metadata, or with a value outside the eight defined orientation
 * tags, is treated as {@link #UPRIGHT}. The {@code switch} is exhaustive over the enum, so adding a
 * new orientation is a compile error until its transform is written.</p>
 */
enum ExifOrientation {

    UPRIGHT(1),
    MIRRORED_HORIZONTAL(2),
    ROTATE_180(3),
    MIRRORED_VERTICAL(4),
    TRANSPOSED(5),
    ROTATE_90_CLOCKWISE(6),
    TRANSVERSE(7),
    ROTATE_90_COUNTERCLOCKWISE(8);

    private final int exifValue;

    ExifOrientation(int exifValue) {
        this.exifValue = exifValue;
    }

    static ExifOrientation fromExifValue(int value) {
        return Arrays.stream(values())
                .filter(orientation -> orientation.exifValue == value)
                .findFirst()
                .orElse(UPRIGHT);
    }

    BufferedImage apply(BufferedImage source) {
        return switch (this) {
            case UPRIGHT -> source;
            case MIRRORED_HORIZONTAL -> transform(source, source.getWidth(), source.getHeight(),
                    graphics -> {
                        graphics.translate(source.getWidth(), 0);
                        graphics.scale(-1, 1);
                    });
            case ROTATE_180 -> transform(source, source.getWidth(), source.getHeight(),
                    graphics -> {
                        graphics.translate(source.getWidth(), source.getHeight());
                        graphics.rotate(Math.PI);
                    });
            case MIRRORED_VERTICAL -> transform(source, source.getWidth(), source.getHeight(),
                    graphics -> {
                        graphics.translate(0, source.getHeight());
                        graphics.scale(1, -1);
                    });
            case TRANSPOSED -> flipHorizontal(rotate90Clockwise(source));
            case ROTATE_90_CLOCKWISE -> rotate90Clockwise(source);
            case TRANSVERSE -> flipVertical(rotate90Clockwise(source));
            case ROTATE_90_COUNTERCLOCKWISE -> transform(source, source.getHeight(),
                    source.getWidth(), graphics -> {
                        graphics.translate(0, source.getWidth());
                        graphics.rotate(-Math.PI / 2);
                    });
        };
    }

    private static BufferedImage rotate90Clockwise(BufferedImage source) {
        return transform(source, source.getHeight(), source.getWidth(), graphics -> {
            graphics.translate(source.getHeight(), 0);
            graphics.rotate(Math.PI / 2);
        });
    }

    private static BufferedImage flipHorizontal(BufferedImage source) {
        return transform(source, source.getWidth(), source.getHeight(), graphics -> {
            graphics.translate(source.getWidth(), 0);
            graphics.scale(-1, 1);
        });
    }

    private static BufferedImage flipVertical(BufferedImage source) {
        return transform(source, source.getWidth(), source.getHeight(), graphics -> {
            graphics.translate(0, source.getHeight());
            graphics.scale(1, -1);
        });
    }

    private static BufferedImage transform(BufferedImage source,
                                           int width,
                                           int height,
                                           java.util.function.Consumer<Graphics2D> transform) {
        BufferedImage result = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = result.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                    RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            graphics.setRenderingHint(RenderingHints.KEY_RENDERING,
                    RenderingHints.VALUE_RENDER_QUALITY);
            transform.accept(graphics);
            graphics.drawImage(source, 0, 0, null);
        } finally {
            graphics.dispose();
        }
        return result;
    }
}
