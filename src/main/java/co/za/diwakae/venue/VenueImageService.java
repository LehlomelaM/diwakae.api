package co.za.diwakae.venue;

import co.za.diwakae.event.image.ImageNamespace;
import co.za.diwakae.event.image.ImageProcessor;
import co.za.diwakae.event.image.ImageStorage;
import co.za.diwakae.event.image.InvalidMediaKeyException;
import co.za.diwakae.event.image.MediaStorageException;
import co.za.diwakae.event.image.ProcessedImage;
import co.za.diwakae.venue.dto.VenueImageResponse;
import co.za.diwakae.venue.dto.VenueProfileResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.time.Instant;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The image lifecycle of a venue page: upload, delete, reorder, renumber and removal of the stored
 * files.
 *
 * <p>Uploads follow the event feature's three-phase pattern: a cheap read-only capacity/ownership
 * check, image processing and disk writes outside any transaction, then a short locked transaction
 * that re-checks ownership/capacity and inserts the row. Files written in phase two are removed
 * when the database step fails for any reason, and the original failure is rethrown unchanged.</p>
 */
@Service
public class VenueImageService {

    private static final Logger log = LoggerFactory.getLogger(VenueImageService.class);
    private static final String IMAGE_LIMIT_MESSAGE =
            "A venue may have at most " + VenueImage.MAX_POSITION + " images";

    private final VenueProfileRepository venueProfileRepository;
    private final VenueImageRepository venueImageRepository;
    private final ImageProcessor imageProcessor;
    private final ImageStorage imageStorage;
    private final VenueResponseMapper responseMapper;
    private final TransactionTemplate transactionTemplate;
    private final TransactionTemplate readOnlyTransactionTemplate;

    public VenueImageService(VenueProfileRepository venueProfileRepository,
                             VenueImageRepository venueImageRepository,
                             ImageProcessor imageProcessor,
                             ImageStorage imageStorage,
                             VenueResponseMapper responseMapper,
                             PlatformTransactionManager transactionManager) {
        this.venueProfileRepository =
                Objects.requireNonNull(venueProfileRepository, "venueProfileRepository");
        this.venueImageRepository =
                Objects.requireNonNull(venueImageRepository, "venueImageRepository");
        this.imageProcessor = Objects.requireNonNull(imageProcessor, "imageProcessor");
        this.imageStorage = Objects.requireNonNull(imageStorage, "imageStorage");
        this.responseMapper = Objects.requireNonNull(responseMapper, "responseMapper");
        this.transactionTemplate = new TransactionTemplate(
                Objects.requireNonNull(transactionManager, "transactionManager"));
        this.readOnlyTransactionTemplate = new TransactionTemplate(transactionManager);
        this.readOnlyTransactionTemplate.setReadOnly(true);
    }

    public VenueImageResponse addImage(Long venueId, Long accountId, MultipartFile file) {
        // Phase 1: a short read-only check so an unowned or full venue never pays for
        // decoding/resizing/disk writes.
        VenueProfile profile = requireImageSlot(venueId, accountId);

        // Phase 2: processing and disk writes happen outside any database transaction.
        ProcessedImage processed = imageProcessor.process(file);
        String objectKey = imageStorage.store(ImageNamespace.VENUES, profile.getId(), processed.variants());

        boolean persisted = false;
        try {
            // Phase 3: lock the venue row, re-check ownership/capacity and insert in one short
            // transaction.
            VenueImageResponse response = persistImage(venueId, accountId, processed, objectKey);
            persisted = true;
            return response;
        } finally {
            // Any failure before the row commits leaves the phase-two files orphaned.
            if (!persisted) {
                deleteImageFilesBestEffort(objectKey);
            }
        }
    }

    public void deleteImage(Long venueId, Long imageId, Long accountId) {
        String objectKey = Objects.requireNonNull(
                transactionTemplate.execute(status -> {
                    VenueProfile profile = venueProfileRepository.findByIdAndUserId(venueId, accountId)
                            .orElseThrow(VenueProfileNotFoundException::new);

                    VenueImage image = requireImage(profile, imageId);
                    profile.getImages().remove(image);
                    venueImageRepository.delete(image);
                    // Flush first: the row must leave the unique (venue_id, position) index before
                    // the remaining rows can move down into its slot.
                    venueImageRepository.flush();
                    renumberImages(profile);
                    return image.getObjectKey();
                }),
                "deleteImage transaction returned no result");

        // The row delete has committed; files are removed afterwards, best-effort. A failure here
        // must not turn a completed delete into a 500.
        deleteImageFilesBestEffort(objectKey);
    }

    /**
     * Replaces the venue's image order with {@code imageIds}.
     *
     * <p>The list must name every image of this venue exactly once; empty, duplicate, short, long or
     * foreign lists are rejected with 400. Position {@code 1} becomes the venue's cover image, the
     * one event cards show. Another account's venue is a 404.</p>
     */
    @Transactional
    public VenueProfileResponse reorderImages(Long venueId, Long accountId, List<Long> imageIds) {
        VenueProfile profile = venueProfileRepository.findByIdAndUserId(venueId, accountId)
                .orElseThrow(VenueProfileNotFoundException::new);
        List<VenueImage> images = imagesByPosition(profile);
        List<Long> requestedOrder = validateImageOrder(imageIds, images);

        if (requestedOrder.equals(images.stream().map(VenueImage::getId).toList())) {
            return responseMapper.toResponse(profile);
        }

        rewriteOrder(venueId, images, requestedOrder);
        VenueProfile reordered = venueProfileRepository.findWithImagesById(venueId)
                .orElseThrow(VenueProfileNotFoundException::new);
        return responseMapper.toResponse(reordered);
    }

    private VenueImageResponse persistImage(Long venueId,
                                            Long accountId,
                                            ProcessedImage processed,
                                            String objectKey) {
        VenueImageResponse response = transactionTemplate.execute(status -> {
            VenueProfile locked = venueProfileRepository.findByIdForUpdate(venueId)
                    .orElseThrow(VenueProfileNotFoundException::new);
            requireOwner(locked, accountId);
            short position = nextFreePosition(locked);

            VenueImage image = VenueImage.create(
                    locked,
                    objectKey,
                    position,
                    processed.width(),
                    processed.height(),
                    Instant.now());
            venueImageRepository.saveAndFlush(image);
            return responseMapper.toImageResponse(image);
        });
        return Objects.requireNonNull(response, "addImage transaction returned no result");
    }

    private VenueProfile requireImageSlot(Long venueId, Long accountId) {
        return Objects.requireNonNull(
                readOnlyTransactionTemplate.execute(status -> {
                    VenueProfile profile = venueProfileRepository.findByIdAndUserId(venueId, accountId)
                            .orElseThrow(VenueProfileNotFoundException::new);
                    nextFreePosition(profile);
                    return profile;
                }),
                "requireImageSlot transaction returned no result");
    }

    /**
     * A reorder on a full page is a permutation with no free position: any single-row move would
     * transiently duplicate a {@code (venue_id, position)} value, and the CHECK rejects the usual
     * high-offset trick because positions must stay in 1..3. Free every slot by deleting the rows,
     * then re-insert them with their original ids in the requested order.
     */
    private void rewriteOrder(Long venueId, List<VenueImage> images, List<Long> requestedOrder) {
        Map<Long, VenueImage> byId = images.stream()
                .collect(Collectors.toMap(VenueImage::getId, Function.identity()));

        venueImageRepository.deleteAllByVenueId(venueId);
        for (int index = 0; index < requestedOrder.size(); index++) {
            VenueImage image = byId.get(requestedOrder.get(index));
            venueImageRepository.insertWithId(
                    image.getId(),
                    venueId,
                    image.getObjectKey(),
                    (short) (index + 1),
                    image.getWidth(),
                    image.getHeight(),
                    image.getCreatedAt());
        }
    }

    private static VenueImage requireImage(VenueProfile profile, Long imageId) {
        return profile.getImages().stream()
                .filter(candidate -> candidate.getId().equals(imageId))
                .findFirst()
                .orElseThrow(VenueImageNotFoundException::new);
    }

    private static void requireOwner(VenueProfile profile, Long accountId) {
        if (!profile.getUserId().equals(accountId)) {
            throw new VenueProfileNotFoundException();
        }
    }

    private static short nextFreePosition(VenueProfile profile) {
        Set<Short> used = profile.getImages().stream()
                .map(VenueImage::getPosition)
                .collect(Collectors.toSet());
        for (short position = VenueImage.MIN_POSITION; position <= VenueImage.MAX_POSITION; position++) {
            if (!used.contains(position)) {
                return position;
            }
        }
        throw new VenueImageLimitException(IMAGE_LIMIT_MESSAGE);
    }

    /**
     * Compacts the remaining images back onto positions 1..N in their existing order. The caller
     * has already flushed the delete, so the lowest free slot is available; walking upwards means
     * each move targets a slot the previous move vacated.
     */
    private void renumberImages(VenueProfile profile) {
        List<VenueImage> remaining = imagesByPosition(profile);
        short position = VenueImage.MIN_POSITION;
        for (VenueImage image : remaining) {
            if (image.getPosition() != position) {
                image.setPosition(position);
                venueImageRepository.saveAndFlush(image);
            }
            position++;
        }
    }

    private static List<VenueImage> imagesByPosition(VenueProfile profile) {
        return profile.getImages().stream()
                .sorted(Comparator.comparingInt(VenueImage::getPosition))
                .toList();
    }

    private static List<Long> validateImageOrder(List<Long> imageIds, List<VenueImage> images) {
        if (imageIds == null || imageIds.isEmpty()) {
            throw new InvalidVenueImageOrderException("imageIds: must not be empty");
        }
        if (imageIds.stream().anyMatch(Objects::isNull)) {
            throw new InvalidVenueImageOrderException("imageIds: must not contain null");
        }
        if (new HashSet<>(imageIds).size() != imageIds.size()) {
            throw new InvalidVenueImageOrderException("imageIds: must not contain duplicates");
        }
        if (imageIds.size() != images.size()) {
            throw new InvalidVenueImageOrderException(
                    "imageIds: must list exactly " + images.size() + " image(s)");
        }

        Set<Long> ownedIds = images.stream()
                .map(VenueImage::getId)
                .collect(Collectors.toSet());
        if (!ownedIds.equals(Set.copyOf(imageIds))) {
            throw new InvalidVenueImageOrderException(
                    "imageIds: must list only this venue's images");
        }
        return List.copyOf(imageIds);
    }

    private void deleteImageFilesBestEffort(String objectKey) {
        try {
            imageStorage.deleteAll(objectKey);
        } catch (MediaStorageException | InvalidMediaKeyException ex) {
            log.error("Could not delete image files for {}; database work has already completed",
                    objectKey, ex);
        }
    }
}
