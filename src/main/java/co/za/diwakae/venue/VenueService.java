package co.za.diwakae.venue;

import co.za.diwakae.event.VenueSummary;
import co.za.diwakae.event.VenueSummaryProvider;
import co.za.diwakae.event.image.ImageNamespace;
import co.za.diwakae.event.image.ImageProcessor;
import co.za.diwakae.event.image.ImageStorage;
import co.za.diwakae.event.image.ImageVariantPolicy;
import co.za.diwakae.event.image.InvalidMediaKeyException;
import co.za.diwakae.event.image.MediaStorageException;
import co.za.diwakae.event.image.MediaUrlBuilder;
import co.za.diwakae.event.image.ProcessedImage;
import co.za.diwakae.venue.dto.VenueCreateRequest;
import co.za.diwakae.venue.dto.VenueImageResponse;
import co.za.diwakae.venue.dto.VenueImageVariantResponse;
import co.za.diwakae.venue.dto.VenueProfileRequest;
import co.za.diwakae.venue.dto.VenueProfileResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.time.Instant;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Owns the venue page rules and the read-only seam the event feed uses.
 *
 * <p>One account may own several venue pages. Every owner-scoped operation resolves the page by its
 * id and the authenticated account together, so another account's page answers 404 rather than 403
 * and can never be modified.</p>
 *
 * <p>Uploads follow the event feature's three-phase pattern: a cheap read-only capacity/ownership
 * check, image processing and disk writes outside any transaction, then a short locked transaction
 * that re-checks ownership/capacity and inserts the row. A failure after the files were written
 * removes them best-effort.</p>
 */
@Service
public class VenueService implements VenueSummaryProvider {

    private static final Logger log = LoggerFactory.getLogger(VenueService.class);

    static final int MAX_IMAGES = 3;
    private static final String IMAGE_LIMIT_MESSAGE =
            "A venue may have at most " + MAX_IMAGES + " images";

    private static final int MAX_NAME_LENGTH = 255;
    private static final int MAX_PHONE_LENGTH = 64;
    private static final int MAX_POSTAL_CODE_LENGTH = 16;

    private final VenueProfileRepository venueProfileRepository;
    private final VenueImageRepository venueImageRepository;
    private final ImageProcessor imageProcessor;
    private final ImageStorage imageStorage;
    private final MediaUrlBuilder mediaUrlBuilder;
    private final TransactionTemplate transactionTemplate;
    private final TransactionTemplate readOnlyTransactionTemplate;

    public VenueService(VenueProfileRepository venueProfileRepository,
                        VenueImageRepository venueImageRepository,
                        ImageProcessor imageProcessor,
                        ImageStorage imageStorage,
                        MediaUrlBuilder mediaUrlBuilder,
                        PlatformTransactionManager transactionManager) {
        this.venueProfileRepository = venueProfileRepository;
        this.venueImageRepository = venueImageRepository;
        this.imageProcessor = imageProcessor;
        this.imageStorage = imageStorage;
        this.mediaUrlBuilder = mediaUrlBuilder;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.readOnlyTransactionTemplate = new TransactionTemplate(transactionManager);
        this.readOnlyTransactionTemplate.setReadOnly(true);
    }

    /**
     * Creates one more venue page for the authenticated account. Only the name is required; the
     * remaining required columns receive safe defaults until the venue edits them.
     */
    @Transactional
    public VenueProfileResponse createProfile(Long accountId, VenueCreateRequest request) {
        String venueName = requireText(request.venueName(), "venueName", MAX_NAME_LENGTH);
        String contactPerson = request.contactPerson() == null
                ? venueName
                : requireText(request.contactPerson(), "contactPerson", MAX_NAME_LENGTH);
        String phone = request.phone() == null
                ? ""
                : requireText(request.phone(), "phone", MAX_PHONE_LENGTH);
        String streetAddress = request.streetAddress() == null
                ? ""
                : requireText(request.streetAddress(), "streetAddress", MAX_NAME_LENGTH);
        String suburb = request.suburb() == null
                ? ""
                : requireText(request.suburb(), "suburb", MAX_NAME_LENGTH);
        String postalCode = request.postalCode() == null
                ? ""
                : requireText(request.postalCode(), "postalCode", MAX_POSTAL_CODE_LENGTH);
        VenueType venueType = request.venueType() == null ? VenueType.OTHER : request.venueType();
        Instant now = Instant.now();

        VenueProfile profile = new VenueProfile(
                accountId,
                venueName,
                contactPerson,
                phone,
                streetAddress,
                suburb,
                postalCode,
                venueType,
                request.description(),
                now,
                now);
        return toResponse(venueProfileRepository.save(profile));
    }

    /** Every venue page owned by the authenticated account. */
    @Transactional(readOnly = true)
    public List<VenueProfileResponse> getProfiles(Long accountId) {
        return venueProfileRepository.findByUserIdOrderByIdAsc(accountId).stream()
                .map(this::toResponse)
                .toList();
    }

    /** One public venue page. It carries no account id, email or password hash. */
    @Transactional(readOnly = true)
    public VenueProfileResponse getPublicProfile(Long venueId) {
        VenueProfile profile = venueProfileRepository.findWithImagesById(venueId)
                .orElseThrow(VenueProfileNotFoundException::new);
        return toResponse(profile);
    }

    /**
     * Partial update of one owned venue page. Only fields present in the request change; the owner
     * always comes from the authenticated account. Another account's page is a 404.
     */
    @Transactional
    public VenueProfileResponse updateProfile(Long venueId, Long accountId,
                                              VenueProfileRequest request) {
        VenueProfile profile = venueProfileRepository.findByIdAndUserId(venueId, accountId)
                .orElseThrow(VenueProfileNotFoundException::new);

        if (request.venueName() != null) {
            profile.setVenueName(requireText(request.venueName(), "venueName", MAX_NAME_LENGTH));
        }
        if (request.contactPerson() != null) {
            profile.setContactPerson(
                    requireText(request.contactPerson(), "contactPerson", MAX_NAME_LENGTH));
        }
        if (request.phone() != null) {
            profile.setPhone(requireText(request.phone(), "phone", MAX_PHONE_LENGTH));
        }
        if (request.streetAddress() != null) {
            profile.setStreetAddress(
                    requireText(request.streetAddress(), "streetAddress", MAX_NAME_LENGTH));
        }
        if (request.suburb() != null) {
            profile.setSuburb(requireText(request.suburb(), "suburb", MAX_NAME_LENGTH));
        }
        if (request.postalCode() != null) {
            profile.setPostalCode(
                    requireText(request.postalCode(), "postalCode", MAX_POSTAL_CODE_LENGTH));
        }
        if (request.venueType() != null) {
            profile.setVenueType(request.venueType());
        }
        if (request.description() != null) {
            profile.setDescription(request.description());
        }
        profile.setUpdatedAt(Instant.now());

        return toResponse(profile);
    }

    public VenueImageResponse addImage(Long venueId, Long accountId, MultipartFile file) {
        // Phase 1: a short read-only check so an unowned or full venue never pays for
        // decoding/resizing/disk writes.
        VenueProfile profile = requireImageSlot(venueId, accountId);

        // Phase 2: processing and disk writes happen outside any database transaction.
        ProcessedImage processed = imageProcessor.process(file);
        String objectKey = imageStorage.store(ImageNamespace.VENUES, profile.getId(), processed.variants());

        try {
            // Phase 3: lock the venue row, re-check ownership/capacity and insert in one short
            // transaction.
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
                return toImageResponse(image);
            });
            return Objects.requireNonNull(response, "addImage transaction returned no result");
        } catch (RuntimeException ex) {
            // The database transaction failed, or the locked re-check found no free slot: remove
            // the files written in phase 2, best-effort.
            deleteImageFilesBestEffort(objectKey);
            throw ex;
        }
    }

    public void deleteImage(Long venueId, Long imageId, Long accountId) {
        String objectKey = Objects.requireNonNull(
                transactionTemplate.execute(status -> {
                    VenueProfile profile = venueProfileRepository.findByIdAndUserId(venueId, accountId)
                            .orElseThrow(VenueProfileNotFoundException::new);

                    VenueImage image = profile.getImages().stream()
                            .filter(candidate -> candidate.getId().equals(imageId))
                            .findFirst()
                            .orElseThrow(VenueImageNotFoundException::new);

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
            return toResponse(profile);
        }

        Map<Long, VenueImage> byId = images.stream()
                .collect(Collectors.toMap(VenueImage::getId, Function.identity()));

        // A reorder on a full page is a permutation with no free position: any single-row move
        // would transiently duplicate a (venue_id, position) value, and the CHECK rejects the
        // usual high-offset trick because positions must stay in 1..3. Free every slot by deleting
        // the rows, then re-insert them with their original ids in the requested order.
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

        VenueProfile reordered = venueProfileRepository.findWithImagesById(venueId)
                .orElseThrow(VenueProfileNotFoundException::new);
        return toResponse(reordered);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<Long, VenueSummary> summariesFor(Collection<Long> venueProfileIds) {
        if (venueProfileIds == null || venueProfileIds.isEmpty()) {
            return Map.of();
        }
        Set<Long> ids = Set.copyOf(venueProfileIds);
        Map<Long, VenueSummary> summaries = new HashMap<>();
        for (VenueProfile profile : venueProfileRepository.findByIdIn(ids)) {
            summaries.put(profile.getId(), new VenueSummary(
                    profile.getVenueName(),
                    cardImageUrl(profile).orElse(null)));
        }
        return Map.copyOf(summaries);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isOwnedBy(Long venueProfileId, Long userId) {
        if (venueProfileId == null || userId == null) {
            return false;
        }
        return venueProfileRepository.existsByIdAndUserId(venueProfileId, userId);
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

    private VenueProfileResponse toResponse(VenueProfile profile) {
        List<VenueImageResponse> images = profile.getImages().stream()
                .sorted(Comparator.comparingInt(VenueImage::getPosition))
                .map(this::toImageResponse)
                .toList();
        return new VenueProfileResponse(
                profile.getId(),
                profile.getVenueName(),
                profile.getContactPerson(),
                profile.getPhone(),
                profile.getStreetAddress(),
                profile.getSuburb(),
                profile.getPostalCode(),
                profile.getVenueType().name(),
                profile.getDescription(),
                images);
    }

    private VenueImageResponse toImageResponse(VenueImage image) {
        List<VenueImageVariantResponse> variants = ImageVariantPolicy.specs(image.getWidth(), image.getHeight())
                .stream()
                .map(spec -> new VenueImageVariantResponse(
                        spec.size(),
                        mediaUrlBuilder.url(image.getObjectKey(), spec.width()),
                        spec.width(),
                        spec.height()))
                .toList();
        return new VenueImageResponse(
                image.getId(),
                image.getPosition(),
                image.getWidth(),
                image.getHeight(),
                variants);
    }

    /**
     * The card-width URL of the position-1 image. The card variant width is taken from the variant
     * policy, because a source narrower than 480 px is stored at its own width and a hard-coded 480
     * would point at a file that was never written.
     */
    private Optional<String> cardImageUrl(VenueProfile profile) {
        return profile.getImages().stream()
                .filter(image -> image.getPosition() == VenueImage.MIN_POSITION)
                .findFirst()
                .map(image -> {
                    int cardWidth = ImageVariantPolicy.specs(image.getWidth(), image.getHeight())
                            .getFirst()
                            .width();
                    return mediaUrlBuilder.url(image.getObjectKey(), cardWidth);
                });
    }

    private static String requireText(String value, String field, int maxLength) {
        if (value == null || value.isBlank()) {
            throw new InvalidVenueProfileException(field + ": must not be blank");
        }
        if (value.length() > maxLength) {
            throw new InvalidVenueProfileException(
                    field + ": must be at most " + maxLength + " characters");
        }
        return value;
    }
}
