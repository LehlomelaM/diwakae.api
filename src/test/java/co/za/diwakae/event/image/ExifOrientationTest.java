package co.za.diwakae.event.image;

import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;

import static org.assertj.core.api.Assertions.assertThat;

class ExifOrientationTest {

    @Test
    void anUnknownExifValueIsTreatedAsUpright() {
        BufferedImage source = new BufferedImage(4, 2, BufferedImage.TYPE_INT_RGB);

        ExifOrientation orientation = ExifOrientation.fromExifValue(99);

        assertThat(orientation).isEqualTo(ExifOrientation.UPRIGHT);
        assertThat(orientation.apply(source)).isSameAs(source);
    }

    @Test
    void aRotatedOrientationSwapsTheDimensions() {
        BufferedImage source = new BufferedImage(4, 2, BufferedImage.TYPE_INT_RGB);

        BufferedImage rotated = ExifOrientation.ROTATE_90_CLOCKWISE.apply(source);

        assertThat(rotated.getWidth()).isEqualTo(2);
        assertThat(rotated.getHeight()).isEqualTo(4);
    }
}
