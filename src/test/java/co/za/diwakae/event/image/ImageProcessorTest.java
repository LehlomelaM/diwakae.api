package co.za.diwakae.event.image;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.web.server.ResponseStatusException;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ImageProcessorTest {

    private final ImageProcessor processor = new ImageProcessor();

    @Test
    void process_emitsOnlyTargetsThatFitTheSourceWidth() {
        ProcessedImage processed = processor.process(file(jpeg(2000, 1000), "image/jpeg"));

        assertThat(processed.width()).isEqualTo(2000);
        assertThat(processed.height()).isEqualTo(1000);
        assertThat(processed.variants()).extracting(ProcessedVariant::size)
                .containsExactly("card", "medium", "large");
        assertThat(processed.variants()).extracting(ProcessedVariant::width)
                .containsExactly(480, 960, 1600);
        assertThat(processed.variants()).extracting(ProcessedVariant::height)
                .containsExactly(240, 480, 800);
        assertThat(processed.variants()).allSatisfy(variant -> {
            assertThat(variant.data()[0] & 0xFF).isEqualTo(0xFF);
            assertThat(variant.data()[1] & 0xFF).isEqualTo(0xD8);
        });
    }

    @Test
    void process_skipsTargetsWiderThanTheSource() {
        ProcessedImage processed = processor.process(file(jpeg(1000, 500), "image/jpeg"));

        assertThat(processed.variants()).extracting(ProcessedVariant::size)
                .containsExactly("card", "medium");
        assertThat(processed.variants()).extracting(ProcessedVariant::width)
                .containsExactly(480, 960);
    }

    @Test
    void process_narrowSourceGetsASingleCardVariantAtItsOwnWidth() {
        ProcessedImage processed = processor.process(file(png(300, 200), "image/png"));

        assertThat(processed.width()).isEqualTo(300);
        assertThat(processed.height()).isEqualTo(200);
        assertThat(processed.variants()).hasSize(1);
        ProcessedVariant variant = processed.variants().get(0);
        assertThat(variant.size()).isEqualTo("card");
        assertThat(variant.width()).isEqualTo(300);
        assertThat(variant.height()).isEqualTo(200);
        // Re-encoded as JPEG even though the upload was a transparent PNG.
        assertThat(variant.data()[0] & 0xFF).isEqualTo(0xFF);
        assertThat(variant.data()[1] & 0xFF).isEqualTo(0xD8);
    }

    @Test
    void process_appliesExifOrientationBeforeChoosingVariantWidths() throws IOException {
        // Source pixels are 100x200, but EXIF orientation 6 rotates them to 200x100.
        byte[] rotated = withExifOrientation(jpeg(100, 200), 6);

        ProcessedImage processed = processor.process(file(rotated, "image/jpeg"));

        assertThat(processed.width()).isEqualTo(200);
        assertThat(processed.height()).isEqualTo(100);
        assertThat(processed.variants()).hasSize(1);
        assertThat(processed.variants().get(0).width()).isEqualTo(200);
        assertThat(processed.variants().get(0).height()).isEqualTo(100);
    }

    @Test
    void process_rejectsUnsupportedDeclaredContentTypeWith415() {
        assertThatThrownBy(() -> processor.process(file(jpeg(100, 100), "image/gif")))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode())
                        .isEqualTo(HttpStatus.UNSUPPORTED_MEDIA_TYPE));
    }

    @Test
    void process_rejectsDecodableButUnsupportedActualFormatWith415() {
        assertThatThrownBy(() -> processor.process(file(gif(100, 100), "image/jpeg")))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode())
                        .isEqualTo(HttpStatus.UNSUPPORTED_MEDIA_TYPE));
    }

    @Test
    void process_rejectsCorruptBytesWith400() {
        MockMultipartFile corrupt = new MockMultipartFile(
                "file", "corrupt.jpg", "image/jpeg", "not-an-image".getBytes(StandardCharsets.UTF_8));

        assertThatThrownBy(() -> processor.process(corrupt))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode())
                        .isEqualTo(HttpStatus.BAD_REQUEST));
    }

    @Test
    void process_rejectsFilesOverTheTenMegabytePerFileCapWith413() {
        MockMultipartFile oversize = new MockMultipartFile(
                "file", "large.jpg", "image/jpeg",
                new byte[(int) ImageProcessor.MAX_FILE_BYTES + 1]);

        assertThatThrownBy(() -> processor.process(oversize))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode())
                        .isEqualTo(HttpStatus.CONTENT_TOO_LARGE));
    }

    @Test
    void process_rejectsEmptyFilesWith400() {
        MockMultipartFile empty = new MockMultipartFile("file", "empty.jpg", "image/jpeg", new byte[0]);

        assertThatThrownBy(() -> processor.process(empty))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode())
                        .isEqualTo(HttpStatus.BAD_REQUEST));
    }

    private static MockMultipartFile file(byte[] bytes, String contentType) {
        return new MockMultipartFile("file", "upload", contentType, bytes);
    }

    private static byte[] jpeg(int width, int height) {
        return image(width, height, "jpg", BufferedImage.TYPE_INT_RGB);
    }

    private static byte[] png(int width, int height) {
        return image(width, height, "png", BufferedImage.TYPE_INT_ARGB);
    }

    private static byte[] gif(int width, int height) {
        return image(width, height, "gif", BufferedImage.TYPE_INT_RGB);
    }

    private static byte[] image(int width, int height, String format, int type) {
        BufferedImage buffered = new BufferedImage(width, height, type);
        Graphics2D graphics = buffered.createGraphics();
        try {
            graphics.setColor(new Color(20, 100, 180, 160));
            graphics.fillRect(0, 0, width, height);
        } finally {
            graphics.dispose();
        }
        try {
            ByteArrayOutputStream output = new ByteArrayOutputStream();
            ImageIO.write(buffered, format, output);
            return output.toByteArray();
        } catch (IOException ex) {
            throw new IllegalStateException(ex);
        }
    }

    /**
     * Inserts a minimal EXIF APP1 segment with an IFD0 orientation tag immediately after SOI.
     */
    private static byte[] withExifOrientation(byte[] jpeg, int orientation) {
        byte[] tiff = new byte[26];
        tiff[0] = 'I';
        tiff[1] = 'I';
        tiff[2] = 0x2A;
        tiff[3] = 0x00;
        tiff[4] = 0x08;
        tiff[5] = 0x00;
        tiff[6] = 0x00;
        tiff[7] = 0x00;
        // One IFD entry: orientation (0x0112), type SHORT (3), count 1, value = orientation.
        tiff[8] = 0x01;
        tiff[9] = 0x00;
        tiff[10] = 0x12;
        tiff[11] = 0x01;
        tiff[12] = 0x03;
        tiff[13] = 0x00;
        tiff[14] = 0x01;
        tiff[15] = 0x00;
        tiff[16] = 0x00;
        tiff[17] = 0x00;
        tiff[18] = (byte) orientation;
        tiff[19] = 0x00;
        // Next IFD offset = 0.
        tiff[20] = 0x00;
        tiff[21] = 0x00;
        tiff[22] = 0x00;
        tiff[23] = 0x00;

        byte[] exifHeader = new byte[] {'E', 'x', 'i', 'f', 0, 0};
        int payloadLength = exifHeader.length + tiff.length;
        int segmentLength = payloadLength + 2;

        ByteArrayOutputStream output = new ByteArrayOutputStream();
        output.write(jpeg, 0, 2);
        output.write(0xFF);
        output.write(0xE1);
        output.write((segmentLength >> 8) & 0xFF);
        output.write(segmentLength & 0xFF);
        output.writeBytes(exifHeader);
        output.writeBytes(tiff);
        output.write(jpeg, 2, jpeg.length - 2);
        return output.toByteArray();
    }
}
