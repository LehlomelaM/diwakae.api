package co.za.diwakae.event.image;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.FileAttribute;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;
import java.util.stream.Stream;

/**
 * Local-filesystem {@link ImageStorage}. The configured root is normalized once; every write or
 * delete is resolved underneath it and the final path is checked so a crafted key can never
 * escape the media directory. Keys and file names are always server-generated UUIDs.
 *
 * <p>Accepted keys are a whitelist, not a free-form path: {@code <namespace>/{numericId}/{uuid}}
 * where the namespace is one of {@link ImageNamespace} ({@code events}, {@code venues}). Anything
 * else - a traversal attempt, an unknown prefix, a non-numeric owner, a missing or malformed UUID -
 * is rejected before it touches the filesystem.</p>
 */
@Component
public class LocalImageStorage implements ImageStorage {

    private static final Logger log = LoggerFactory.getLogger(LocalImageStorage.class);

    /**
     * The only key shapes this service generates or accepts, built from the namespace whitelist:
     * {@code events/{numericId}/{uuid}} and {@code venues/{numericId}/{uuid}}.
     */
    private static final Pattern OBJECT_KEY_PATTERN = Pattern.compile(
            "^" + ImageNamespace.prefixPattern()
                    + "/\\d+/[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$");

    /** Stored variants must be readable by nginx (www-data), not just the application user. */
    private static final Set<PosixFilePermission> FILE_PERMISSIONS =
            PosixFilePermissions.fromString("rw-r--r--");
    private static final FileAttribute<Set<PosixFilePermission>> FILE_PERMISSIONS_ATTRIBUTE =
            PosixFilePermissions.asFileAttribute(FILE_PERMISSIONS);

    private final Path root;

    public LocalImageStorage(@Value("${app.media.root:./build/media}") String mediaRoot) {
        this.root = Paths.get(mediaRoot).toAbsolutePath().normalize();
    }

    @Override
    public String store(ImageNamespace namespace, Long ownerId, List<ProcessedVariant> variants) {
        if (namespace == null || ownerId == null || variants == null || variants.isEmpty()) {
            throw new IllegalArgumentException(
                    "An image namespace, an owner id and at least one variant are required");
        }

        String objectKey = namespace.prefix() + "/" + ownerId + "/" + UUID.randomUUID();
        Path directory = resolveUnderRoot(objectKey).getParent();
        List<Path> written = new ArrayList<>();

        try {
            Files.createDirectories(directory);
            for (ProcessedVariant variant : variants) {
                Path target = directory.resolve(fileName(objectKey, variant.width())).normalize();
                ensureStrictlyUnderRoot(target);
                writeAtomically(target, variant.data());
                written.add(target);
            }
            return objectKey;
        } catch (IOException | RuntimeException ex) {
            written.forEach(this::deleteQuietly);
            if (ex instanceof InvalidMediaKeyException invalidKey) {
                throw invalidKey;
            }
            log.error("Failed to store image {}", objectKey, ex);
            throw new MediaStorageException("Could not store the image", ex);
        }
    }

    @Override
    public void deleteAll(String objectKey) {
        if (objectKey == null || objectKey.isBlank()) {
            return;
        }

        Path base = resolveUnderRoot(objectKey);
        Path directory = base.getParent();
        ensureStrictlyUnderRoot(base);
        if (directory == null) {
            throw new InvalidMediaKeyException();
        }
        // Re-check the directory itself: an earlier normalize must never turn a crafted key into
        // the media root or one of its ancestors before we list its contents.
        ensureStrictlyUnderRoot(directory);
        if (!Files.isDirectory(directory)) {
            return;
        }

        String prefix = base.getFileName().toString() + "-";
        try (Stream<Path> files = Files.list(directory)) {
            List<Path> filesToDelete = files
                    .filter(path -> {
                        String name = path.getFileName().toString();
                        return name.startsWith(prefix) && name.endsWith(".jpg");
                    })
                    .toList();
            for (Path file : filesToDelete) {
                ensureStrictlyUnderRoot(file);
                if (!directory.equals(file.getParent())) {
                    throw new InvalidMediaKeyException();
                }
                Files.deleteIfExists(file);
            }
        } catch (IOException ex) {
            log.error("Failed to delete image files for {}", objectKey, ex);
            throw new MediaStorageException("Could not delete the image files", ex);
        }
    }

    private void writeAtomically(Path target, byte[] data) throws IOException {
        Path temporary = createTemporaryFile(target.getParent());
        try {
            Files.write(temporary, data);
            try {
                Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException ex) {
                Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
            }
            makeReadable(target);
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private Path createTemporaryFile(Path directory) throws IOException {
        if (Files.getFileAttributeView(directory, PosixFileAttributeView.class) != null) {
            try {
                // JDK 21 creates temporary files as 0600; an explicit attribute keeps the final
                // rename readable by nginx instead of returning 403 for every stored variant.
                return Files.createTempFile(directory, ".upload-", ".tmp", FILE_PERMISSIONS_ATTRIBUTE);
            } catch (UnsupportedOperationException ex) {
                // Fall through to the portable variant below.
            }
        }
        return Files.createTempFile(directory, ".upload-", ".tmp");
    }

    private void makeReadable(Path target) throws IOException {
        if (Files.getFileAttributeView(target, PosixFileAttributeView.class) == null) {
            return;
        }
        try {
            Files.setPosixFilePermissions(target, FILE_PERMISSIONS);
        } catch (UnsupportedOperationException ex) {
            // A non-POSIX filesystem reported the view but cannot set permissions; leave the
            // permissions supplied when the temporary file was created.
        }
    }

    private Path resolveUnderRoot(String objectKey) {
        if (objectKey == null || !OBJECT_KEY_PATTERN.matcher(objectKey).matches()) {
            throw new InvalidMediaKeyException();
        }
        Path resolved = root.resolve(objectKey).normalize();
        ensureStrictlyUnderRoot(resolved);
        return resolved;
    }

    /** Rejects the root itself as well as anything outside it; keys must be strictly under root. */
    private void ensureStrictlyUnderRoot(Path path) {
        if (path.equals(root) || !path.startsWith(root)) {
            throw new InvalidMediaKeyException();
        }
    }

    private static String fileName(String objectKey, int width) {
        return Paths.get(objectKey).getFileName() + "-" + width + ".jpg";
    }

    private void deleteQuietly(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException ex) {
            log.warn("Could not delete partially written image {}", path, ex);
        }
    }
}
