package co.za.diwakae.event.image;

import co.za.diwakae.common.exception.RateLimitExceededException;
import com.drew.imaging.ImageMetadataReader;
import com.drew.imaging.ImageProcessingException;
import com.drew.metadata.Metadata;
import com.drew.metadata.MetadataException;
import com.drew.metadata.exif.ExifDirectoryBase;
import com.drew.metadata.exif.ExifIFD0Directory;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.Semaphore;

/**
 * Validates, orients, downscales and re-encodes an uploaded image (event images and venue profile
 * images go through this same pipeline).
 *
 * <p>Validation is deliberately independent of the declared content type: the bytes are decoded
 * by ImageIO and must be a real JPEG or PNG. Dimensions are read with an {@link ImageReader}
 * before the full decode so decompression bombs are rejected while still cheap. Orientation is
 * read with metadata-extractor and applied before the variant widths are chosen. Every output is
 * a fresh progressive JPEG (quality 0.8) with no copied metadata; transparent PNG pixels are
 * flattened onto white.</p>
 *
 * <p>Processing is expensive in heap: a request holds the decoded image, an oriented copy, an RGB
 * copy and the encoded variants at the same time. Only {@value #DEFAULT_MAX_CONCURRENT_PROCESSING}
 * uploads by default (configurable with {@value #MAX_CONCURRENT_PROCESSING_PROPERTY}) are allowed
 * to process at once; further callers are refused immediately with a {@code 429}. The cap exists
 * to bound heap use, not to treat callers fairly: requests are never queued and never wait.</p>
 */
@Component
public class ImageProcessor {

    /**
     * Property that caps how many uploads this component processes at the same time. The default
     * applies when the property is absent, so no {@code application.properties} entry is needed.
     */
    static final String MAX_CONCURRENT_PROCESSING_PROPERTY = "app.image.max-concurrent-processing";
    static final int DEFAULT_MAX_CONCURRENT_PROCESSING = 2;

    /**
     * Must stay in step with {@code spring.servlet.multipart.max-file-size=10MB} in
     * {@code application.properties}: the container rejects larger parts first, while this check
     * also protects non-web callers and keeps the two limits aligned.
     */
    static final long MAX_FILE_BYTES = 10L * 1024 * 1024;

    /**
     * Refused before the full decode, so an oversized or hostile file costs almost nothing. A
     * decoded pixel costs about four bytes of heap and the pipeline holds several full-size copies
     * at once, so the ceiling is a heap bound, not a quality judgement: 25 megapixels is about
     * what a current phone camera produces even when it defaults to a smaller output.
     */
    static final long MAX_PIXELS = 25_000_000L;

    private static final Logger log = LoggerFactory.getLogger(ImageProcessor.class);

    private static final String NOT_DECODABLE = "The uploaded file is not a decodable image";
    private static final String PROCESSING_BUSY =
            "Image processing is busy right now; retry shortly";

    private static final Set<String> ALLOWED_CONTENT_TYPES = Set.of("image/jpeg", "image/png");
    private static final Set<String> ALLOWED_FORMATS = Set.of("jpeg", "jpg", "png");
    private static final float JPEG_QUALITY = 0.8f;

    private final Semaphore processingSlots;

    @Autowired
    public ImageProcessor(
            @Value("${" + MAX_CONCURRENT_PROCESSING_PROPERTY + ":"
                    + DEFAULT_MAX_CONCURRENT_PROCESSING + "}") int maxConcurrentUploads) {
        this(newSemaphore(maxConcurrentUploads));
    }

    ImageProcessor(Semaphore processingSlots) {
        this.processingSlots = Objects.requireNonNull(processingSlots, "processingSlots");
    }

    /**
     * Processes one upload while holding a processing slot. When every slot is taken the caller is
     * refused at once with a rate-limit error instead of being queued, so a burst cannot pin a
     * request thread or grow the heap beyond the cap.
     */
    public ProcessedImage process(MultipartFile file) {
        if (!processingSlots.tryAcquire()) {
            throw new RateLimitExceededException(PROCESSING_BUSY);
        }
        try {
            return processNow(file);
        } finally {
            processingSlots.release();
        }
    }

    private static Semaphore newSemaphore(int maxConcurrentUploads) {
        if (maxConcurrentUploads < 1) {
            throw new IllegalArgumentException(
                    MAX_CONCURRENT_PROCESSING_PROPERTY + " must be at least 1");
        }
        return new Semaphore(maxConcurrentUploads, true);
    }

    private ProcessedImage processNow(MultipartFile file) {
        if (file == null || file.isEmpty()) {
            throw new InvalidImageException("Image file is required");
        }

        String contentType = normalizeContentType(file.getContentType());
        if (!ALLOWED_CONTENT_TYPES.contains(contentType)) {
            throw new UnsupportedImageTypeException(
                    "Unsupported image type; only JPEG and PNG are allowed");
        }
        if (file.getSize() > MAX_FILE_BYTES) {
            throw new ImageTooLargeException("Image file exceeds the maximum allowed size of 10MB");
        }

        byte[] bytes;
        try {
            bytes = file.getBytes();
        } catch (IOException ex) {
            throw new InvalidImageException("Could not read the uploaded image", ex);
        }
        if (bytes.length == 0) {
            throw new InvalidImageException("Image file is required");
        }
        if (bytes.length > MAX_FILE_BYTES) {
            throw new ImageTooLargeException("Image file exceeds the maximum allowed size of 10MB");
        }

        return processBytes(bytes);
    }

    ProcessedImage processBytes(byte[] bytes) {
        BufferedImage decoded = decode(bytes);

        BufferedImage oriented = ExifOrientation
                .fromExifValue(readExifOrientation(bytes))
                .apply(decoded);
        BufferedImage rgb = flattenToRgb(oriented);

        int sourceWidth = rgb.getWidth();
        int sourceHeight = rgb.getHeight();
        List<ProcessedVariant> variants = new ArrayList<>();
        for (ImageVariantPolicy.VariantSpec spec : ImageVariantPolicy.specs(sourceWidth, sourceHeight)) {
            BufferedImage resized = resize(rgb, spec.width(), spec.height());
            variants.add(new ProcessedVariant(
                    spec.size(), resized.getWidth(), resized.getHeight(), encodeJpeg(resized)));
        }
        return new ProcessedImage(sourceWidth, sourceHeight, List.copyOf(variants));
    }

    /**
     * Decodes the bytes into a full image after the cheap header checks. The only recoverable
     * failures are I/O and format ones; anything else thrown by a third-party reader is a bug in
     * that reader and must not be silently turned into a client error.
     */
    private static BufferedImage decode(byte[] bytes) {
        try (ImageInputStream input = ImageIO.createImageInputStream(new ByteArrayInputStream(bytes))) {
            if (input == null) {
                throw new InvalidImageException(NOT_DECODABLE);
            }
            Iterator<ImageReader> readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) {
                throw new InvalidImageException(NOT_DECODABLE);
            }

            ImageReader reader = readers.next();
            try {
                reader.setInput(input, true, true);
                String format = reader.getFormatName() == null
                        ? ""
                        : reader.getFormatName().toLowerCase(Locale.ROOT);
                if (!ALLOWED_FORMATS.contains(format)) {
                    throw new UnsupportedImageTypeException(
                            "Unsupported image format; only JPEG and PNG are allowed");
                }

                int rawWidth = reader.getWidth(0);
                int rawHeight = reader.getHeight(0);
                if (rawWidth <= 0 || rawHeight <= 0) {
                    throw new InvalidImageException(NOT_DECODABLE);
                }
                if ((long) rawWidth * rawHeight > MAX_PIXELS) {
                    throw new InvalidImageException("Image dimensions exceed the maximum allowed "
                            + "25 megapixels; shrink the photo before uploading");
                }

                BufferedImage image = reader.read(0);
                if (image == null) {
                    throw new InvalidImageException(NOT_DECODABLE);
                }
                return image;
            } finally {
                reader.dispose();
            }
        } catch (IOException ex) {
            throw new InvalidImageException(NOT_DECODABLE, ex);
        }
    }

    private static String normalizeContentType(String contentType) {
        if (contentType == null) {
            return "";
        }
        int parameters = contentType.indexOf(';');
        String value = parameters >= 0 ? contentType.substring(0, parameters) : contentType;
        return value.trim().toLowerCase(Locale.ROOT);
    }

    /**
     * EXIF orientation is cosmetic: a file without the tag (PNG, stripped JPEG) or with metadata the
     * extractor cannot parse is treated as upright instead of being rejected. The parse failure is
     * logged at debug level rather than discarded silently.
     */
    private static int readExifOrientation(byte[] bytes) {
        try {
            Metadata metadata = ImageMetadataReader.readMetadata(new ByteArrayInputStream(bytes));
            ExifIFD0Directory directory = metadata.getFirstDirectoryOfType(ExifIFD0Directory.class);
            if (directory != null && directory.containsTag(ExifDirectoryBase.TAG_ORIENTATION)) {
                return directory.getInt(ExifDirectoryBase.TAG_ORIENTATION);
            }
        } catch (ImageProcessingException | MetadataException | IOException ex) {
            log.debug("No usable EXIF orientation; treating the image as upright", ex);
        }
        return 1;
    }

    private static BufferedImage flattenToRgb(BufferedImage source) {
        if (source.getType() == BufferedImage.TYPE_INT_RGB) {
            return source;
        }
        BufferedImage rgb = new BufferedImage(source.getWidth(), source.getHeight(),
                BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = rgb.createGraphics();
        try {
            graphics.setColor(Color.WHITE);
            graphics.fillRect(0, 0, source.getWidth(), source.getHeight());
            graphics.drawImage(source, 0, 0, null);
        } finally {
            graphics.dispose();
        }
        return rgb;
    }

    private static BufferedImage resize(BufferedImage source, int width, int height) {
        if (source.getWidth() == width && source.getHeight() == height) {
            return source;
        }
        BufferedImage resized = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = resized.createGraphics();
        try {
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION,
                    RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            graphics.setRenderingHint(RenderingHints.KEY_RENDERING,
                    RenderingHints.VALUE_RENDER_QUALITY);
            graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                    RenderingHints.VALUE_ANTIALIAS_ON);
            graphics.setRenderingHint(RenderingHints.KEY_COLOR_RENDERING,
                    RenderingHints.VALUE_COLOR_RENDER_QUALITY);
            graphics.setRenderingHint(RenderingHints.KEY_DITHERING,
                    RenderingHints.VALUE_DITHER_ENABLE);
            graphics.drawImage(source, 0, 0, width, height, null);
        } finally {
            graphics.dispose();
        }
        return resized;
    }

    private static byte[] encodeJpeg(BufferedImage image) {
        Iterator<ImageWriter> writers = ImageIO.getImageWritersByFormatName("jpeg");
        if (!writers.hasNext()) {
            throw new MediaStorageException(
                    "No JPEG encoder is available", new IllegalStateException("JPEG writer missing"));
        }
        ImageWriter writer = writers.next();
        ImageWriteParam parameters = writer.getDefaultWriteParam();
        parameters.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
        parameters.setCompressionQuality(JPEG_QUALITY);
        parameters.setProgressiveMode(ImageWriteParam.MODE_DEFAULT);

        ByteArrayOutputStream output = new ByteArrayOutputStream();
        try (ImageOutputStream imageOutput = ImageIO.createImageOutputStream(output)) {
            writer.setOutput(imageOutput);
            writer.write(null, new IIOImage(image, null, null), parameters);
        } catch (IOException ex) {
            // Encoding is a server-side operation; a failure here is not the client's fault.
            throw new MediaStorageException("Could not process the uploaded image", ex);
        } finally {
            writer.dispose();
        }
        return output.toByteArray();
    }
}
