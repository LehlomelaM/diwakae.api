package co.za.diwakae.event.image;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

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
 */
@Component
public class LocalImageStorage implements ImageStorage {

    private static final Logger log = LoggerFactory.getLogger(LocalImageStorage.class);

    /** The only key shape this service ever generates or accepts: events/{numericId}/{uuid}. */
    private static final Pattern OBJECT_KEY_PATTERN = Pattern.compile(
            "events/\\d+/[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}");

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
    public String store(Long eventId, List<ProcessedVariant> variants) {
        if (eventId == null || variants == null || variants.isEmpty()) {
            throw new IllegalArgumentException("An event id and at least one variant are required");
        }

        String objectKey = "events/" + eventId + "/" + UUID.randomUUID();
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
            if (ex instanceof ResponseStatusException responseStatusException) {
                throw responseStatusException;
            }
            log.error("Failed to store event image {}", objectKey, ex);
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "Could not store the event image", ex);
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
            throw invalidObjectKey();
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
                    throw invalidObjectKey();
                }
                Files.deleteIfExists(file);
            }
        } catch (IOException ex) {
            log.error("Failed to delete event image files for {}", objectKey, ex);
            throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                    "Could not delete the event image files", ex);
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
            throw invalidObjectKey();
        }
        Path resolved = root.resolve(objectKey).normalize();
        ensureStrictlyUnderRoot(resolved);
        return resolved;
    }

    /** Rejects the root itself as well as anything outside it; keys must be strictly under root. */
    private void ensureStrictlyUnderRoot(Path path) {
        if (path.equals(root) || !path.startsWith(root)) {
            throw invalidObjectKey();
        }
    }

    private static ResponseStatusException invalidObjectKey() {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid media object key");
    }

    private static String fileName(String objectKey, int width) {
        return Paths.get(objectKey).getFileName() + "-" + width + ".jpg";
    }

    private void deleteQuietly(Path path) {
        try {
            Files.deleteIfExists(path);
        } catch (IOException ex) {
            log.warn("Could not delete partially written event image {}", path, ex);
        }
    }
}
