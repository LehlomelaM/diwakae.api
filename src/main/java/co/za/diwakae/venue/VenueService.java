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
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Owns the venue profile rules and the read-only seam the event feed uses.
 *
 * <p>Uploads follow the event feature's three-phase pattern: a cheap read-only capacity/ownership
 * check, image processing and disk writes outside any transaction, then a short locked transaction
 * that re-checks capacity and inserts the row. A failure after the files were written removes them
 * best-effort.</p>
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

    /** The authenticated venue's own profile. A missing row is a 404; reads never create one. */
    @Transactional(readOnly = true)
    public VenueProfileResponse getProfile(Long accountId) {
        VenueProfile profile = venueProfileRepository.findByUserId(accountId)
                .orElseThrow(VenueProfileNotFoundException::new);
        return toResponse(profile);
    }

    /**
     * Partial update. Only fields present in the request change; the owner always comes from the
     * authenticated account. Backfilled rows with empty strings remain readable and editable.
     */
    @Transactional
    public VenueProfileResponse updateProfile(Long accountId, VenueProfileRequest request) {
        VenueProfile profile = venueProfileRepository.findByUserId(accountId)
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

    public VenueImageResponse addImage(Long accountId, MultipartFile file) {
        // Phase 1: a short read-only check so an unauthorised caller or a full profile never pays
        // for decoding/resizing/disk writes.
        VenueProfile profile = requireImageSlot(accountId);

        // Phase 2: processing and disk writes happen outside any database transaction.
        ProcessedImage processed = imageProcessor.process(file);
        String objectKey = imageStorage.store(ImageNamespace.VENUES, profile.getId(), processed.variants());

        try {
            // Phase 3: lock the profile row, re-check capacity and insert in one short transaction.
            VenueImageResponse response = transactionTemplate.execute(status -> {
                VenueProfile locked = venueProfileRepository.findByUserIdForUpdate(accountId)
                        .orElseThrow(VenueProfileNotFoundException::new);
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

    public void deleteImage(Long accountId, Long imageId) {
        String objectKey = Objects.requireNonNull(
                transactionTemplate.execute(status -> {
                    VenueProfile profile = venueProfileRepository.findByUserId(accountId)
                            .orElseThrow(VenueProfileNotFoundException::new);

                    VenueImage image = profile.getImages().stream()
                            .filter(candidate -> candidate.getId().equals(imageId))
                            .findFirst()
                            .orElseThrow(VenueImageNotFoundException::new);

                    profile.getImages().remove(image);
                    venueImageRepository.delete(image);
                    venueImageRepository.flush();
                    return image.getObjectKey();
                }),
                "deleteImage transaction returned no result");

        // The row delete has committed; files are removed afterwards, best-effort. A failure here
        // must not turn a completed delete into a 500.
        deleteImageFilesBestEffort(objectKey);
    }

    @Override
    @Transactional(readOnly = true)
    public Map<Long, VenueSummary> summariesFor(Collection<Long> venueAccountIds) {
        if (venueAccountIds == null || venueAccountIds.isEmpty()) {
            return Map.of();
        }
        Set<Long> ids = Set.copyOf(venueAccountIds);
        Map<Long, VenueSummary> summaries = new HashMap<>();
        for (VenueProfile profile : venueProfileRepository.findByUserIdIn(ids)) {
            summaries.put(profile.getUserId(), new VenueSummary(
                    profile.getVenueName(),
                    cardImageUrl(profile).orElse(null)));
        }
        return Map.copyOf(summaries);
    }

    private VenueProfile requireImageSlot(Long accountId) {
        return Objects.requireNonNull(
                readOnlyTransactionTemplate.execute(status -> {
                    VenueProfile profile = venueProfileRepository.findByUserId(accountId)
                            .orElseThrow(VenueProfileNotFoundException::new);
                    nextFreePosition(profile);
                    return profile;
                }),
                "requireImageSlot transaction returned no result");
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
        if (value.isBlank()) {
            throw new InvalidVenueProfileException(field + ": must not be blank");
        }
        if (value.length() > maxLength) {
            throw new InvalidVenueProfileException(
                    field + ": must be at most " + maxLength + " characters");
        }
        return value;
    }
}
