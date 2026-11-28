package co.za.diwakae.event.image;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LocalImageStorageTest {

    private static final List<ProcessedVariant> VARIANTS = List.of(
            new ProcessedVariant("card", 480, 240, new byte[] {1, 2, 3}),
            new ProcessedVariant("medium", 960, 480, new byte[] {4, 5, 6}));

    @TempDir
    Path tempDir;

    private Path root;
    private LocalImageStorage storage;

    @BeforeEach
    void setUp() {
        root = tempDir.resolve("media");
        storage = new LocalImageStorage(root.toString());
    }

    @Test
    void store_writesEveryVariantWithWorldReadablePermissionsOnPosixFilesystems() throws IOException {
        String objectKey = storage.store(42L, VARIANTS);

        assertThat(objectKey).matches("events/42/[0-9a-f-]{36}");
        List<Path> files = List.of(
                root.resolve(objectKey + "-480.jpg"),
                root.resolve(objectKey + "-960.jpg"));
        assertThat(files).allSatisfy(path -> {
            assertThat(path).isRegularFile();
            if (Files.getFileAttributeView(path, PosixFileAttributeView.class) != null) {
                // nginx (www-data) must be able to read the file, not only the application user.
                assertThat(Files.getPosixFilePermissions(path))
                        .containsExactlyInAnyOrderElementsOf(
                                PosixFilePermissions.fromString("rw-r--r--"));
            }
        });
    }

    @Test
    void store_acceptsTheVenueNamespaceAndWritesUnderTheVenuesPrefix() {
        String objectKey = storage.store(ImageNamespace.VENUES, 7L, VARIANTS);

        assertThat(objectKey).matches("venues/7/[0-9a-f-]{36}");
        assertThat(root.resolve(objectKey + "-480.jpg")).exists();
        assertThat(root.resolve(objectKey + "-960.jpg")).exists();
    }

    @Test
    void store_keepsCreatedDirectoriesTraversableWithoutForcingUnexpectedModes() throws IOException {
        String objectKey = storage.store(42L, VARIANTS);

        Path directory = root.resolve(objectKey).getParent();
        assertThat(directory).isDirectory();
        if (Files.getFileAttributeView(directory, PosixFileAttributeView.class) != null) {
            // createDirectories applies the process umask (0755 under umask 022); only the
            // ownership write/read/traverse bits are required, not an exact mode.
            assertThat(Files.getPosixFilePermissions(directory))
                    .contains(
                            java.nio.file.attribute.PosixFilePermission.OWNER_READ,
                            java.nio.file.attribute.PosixFilePermission.OWNER_WRITE,
                            java.nio.file.attribute.PosixFilePermission.OWNER_EXECUTE);
            assertThat(Files.isReadable(directory)).isTrue();
            assertThat(Files.isExecutable(directory)).isTrue();
        }
    }

    @Test
    void deleteAll_removesEveryVariantForTheKeyAndLeavesOtherImagesAlone() {
        String first = storage.store(42L, VARIANTS);
        String second = storage.store(42L, VARIANTS);
        List<Path> firstFiles = List.of(
                root.resolve(first + "-480.jpg"),
                root.resolve(first + "-960.jpg"));
        List<Path> secondFiles = List.of(
                root.resolve(second + "-480.jpg"),
                root.resolve(second + "-960.jpg"));

        storage.deleteAll(first);

        assertThat(firstFiles).noneMatch(Files::exists);
        assertThat(secondFiles).allMatch(Files::exists);
    }

    @Test
    void deleteAll_removesVenueImageVariantsToo() {
        String first = storage.store(ImageNamespace.VENUES, 7L, VARIANTS);
        String second = storage.store(ImageNamespace.VENUES, 7L, VARIANTS);
        List<Path> firstFiles = List.of(
                root.resolve(first + "-480.jpg"),
                root.resolve(first + "-960.jpg"));
        List<Path> secondFiles = List.of(
                root.resolve(second + "-480.jpg"),
                root.resolve(second + "-960.jpg"));

        storage.deleteAll(first);

        assertThat(firstFiles).noneMatch(Files::exists);
        assertThat(secondFiles).allMatch(Files::exists);
    }

    @Test
    void deleteAll_rejectsCraftedKeysAndCannotDeleteFilesOutsideTheRoot() throws IOException {
        Files.createDirectories(tempDir);
        Path outsideSentinel = tempDir.resolve("media-sentinel.jpg");
        Files.writeString(outsideSentinel, "outside");
        Files.createDirectories(root);
        Path siblingSentinel = root.resolve("events-sentinel.jpg");
        Files.writeString(siblingSentinel, "inside root but outside an event directory");

        String uuid = UUID.randomUUID().toString();

        assertThatThrownBy(() -> storage.deleteAll("../media"))
                .isInstanceOf(InvalidMediaKeyException.class);
        assertThatThrownBy(() -> storage.deleteAll("../media/.."))
                .isInstanceOf(InvalidMediaKeyException.class);
        assertThatThrownBy(() -> storage.deleteAll("events/42/.."))
                .isInstanceOf(InvalidMediaKeyException.class);
        assertThatThrownBy(() -> storage.deleteAll("events/42/not-a-uuid"))
                .isInstanceOf(InvalidMediaKeyException.class);
        // Path traversal dressed as a whitelisted prefix.
        assertThatThrownBy(() -> storage.deleteAll("events/42/../43/" + uuid))
                .isInstanceOf(InvalidMediaKeyException.class);
        assertThatThrownBy(() -> storage.deleteAll("events/" + uuid))
                .isInstanceOf(InvalidMediaKeyException.class);
        assertThatThrownBy(() -> storage.deleteAll("events/42/" + uuid + "/extra"))
                .isInstanceOf(InvalidMediaKeyException.class);
        // Unknown or misspelt prefixes are not part of the whitelist.
        assertThatThrownBy(() -> storage.deleteAll("venue/42/" + uuid))
                .isInstanceOf(InvalidMediaKeyException.class);
        assertThatThrownBy(() -> storage.deleteAll("users/42/" + uuid))
                .isInstanceOf(InvalidMediaKeyException.class);
        assertThatThrownBy(() -> storage.deleteAll("Events/42/" + uuid))
                .isInstanceOf(InvalidMediaKeyException.class);
        assertThatThrownBy(() -> storage.deleteAll("venues/not-a-number/" + uuid))
                .isInstanceOf(InvalidMediaKeyException.class);
        storage.deleteAll("");

        assertThat(outsideSentinel).exists();
        assertThat(siblingSentinel).exists();
    }
}
