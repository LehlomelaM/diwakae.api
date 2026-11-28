package co.za.diwakae.event;

import co.za.diwakae.event.dto.EventImageResponse;
import co.za.diwakae.event.dto.EventResponse;
import co.za.diwakae.event.image.ImageNamespace;
import co.za.diwakae.event.image.ImageProcessor;
import co.za.diwakae.event.image.ImageStorage;
import co.za.diwakae.event.image.InvalidMediaKeyException;
import co.za.diwakae.event.image.MediaStorageException;
import co.za.diwakae.event.image.ProcessedImage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * The image lifecycle of an event: upload, delete, reorder, renumber and removal of the stored
 * files.
 *
 * <p>Uploads are split into three phases so expensive decoding and disk writes never hold a
 * database transaction. The row insert locks the event and re-checks ownership and capacity. When
 * the database step fails after files were written, those files are removed best-effort and the
 * original failure is rethrown unchanged.</p>
 */
@Service
public class EventImageService {

    private static final Logger log = LoggerFactory.getLogger(EventImageService.class);
    private static final int MAX_IMAGES = 3;

    private final EventRepository eventRepository;
    private final EventImageRepository eventImageRepository;
    private final ImageProcessor imageProcessor;
    private final ImageStorage imageStorage;
    private final EventAccess eventAccess;
    private final EventResponseMapper responseMapper;
    private final TransactionTemplate transactionTemplate;
    private final TransactionTemplate readOnlyTransactionTemplate;

    public EventImageService(EventRepository eventRepository,
                             EventImageRepository eventImageRepository,
                             ImageProcessor imageProcessor,
                             ImageStorage imageStorage,
                             EventAccess eventAccess,
                             EventResponseMapper responseMapper,
                             PlatformTransactionManager transactionManager) {
        this.eventRepository = Objects.requireNonNull(eventRepository, "eventRepository");
        this.eventImageRepository = Objects.requireNonNull(
                eventImageRepository, "eventImageRepository");
        this.imageProcessor = Objects.requireNonNull(imageProcessor, "imageProcessor");
        this.imageStorage = Objects.requireNonNull(imageStorage, "imageStorage");
        this.eventAccess = Objects.requireNonNull(eventAccess, "eventAccess");
        this.responseMapper = Objects.requireNonNull(responseMapper, "responseMapper");
        this.transactionTemplate = new TransactionTemplate(
                Objects.requireNonNull(transactionManager, "transactionManager"));
        this.readOnlyTransactionTemplate = new TransactionTemplate(transactionManager);
        this.readOnlyTransactionTemplate.setReadOnly(true);
    }

    public EventImageResponse addImage(Long eventId, MultipartFile file, Long userId) {
        requireImageSlot(eventId, userId);

        ProcessedImage processed = imageProcessor.process(file);
        String objectKey = imageStorage.store(ImageNamespace.EVENTS, eventId, processed.variants());

        boolean persisted = false;
        try {
            EventImageResponse response = persistImage(eventId, userId, processed, objectKey);
            persisted = true;
            return response;
        } finally {
            // Any failure before the row commits leaves the phase-two files orphaned.
            if (!persisted) {
                deleteFilesBestEffort(objectKey);
            }
        }
    }

    public void deleteImage(Long eventId, Long imageId, Long userId) {
        String objectKey = Objects.requireNonNull(
                transactionTemplate.execute(status -> {
                    Event event = eventRepository.findWithImagesById(eventId)
                            .orElseThrow(EventNotFoundException::new);
                    eventAccess.requireOwner(event, userId);
                    EventImage image = requireImage(event, imageId);

                    event.getImages().remove(image);
                    eventImageRepository.delete(image);
                    // The row must leave the unique (event_id, position) index before the
                    // remaining rows move down into its slot.
                    eventImageRepository.flush();
                    renumberImages(event);
                    return image.getObjectKey();
                }),
                "deleteImage transaction returned no result");

        deleteFilesBestEffort(objectKey);
    }

    /**
     * Replaces the event's image order with {@code imageIds}. The list must name every image of
     * this event exactly once; empty, duplicate, short, long or foreign lists are rejected with
     * 400. Position {@code 1} becomes the event's cover image.
     */
    @Transactional
    public EventResponse reorderImages(Long eventId, Long userId, List<Long> imageIds) {
        Event event = eventRepository.findWithImagesById(eventId)
                .orElseThrow(EventNotFoundException::new);
        eventAccess.requireOwnerOrHide(event, userId);

        List<EventImage> images = imagesByPosition(event);
        List<Long> requestedOrder = EventImageOrder.of(imageIds, images).ids();
        if (requestedOrder.equals(EventImageOrder.idsOf(images))) {
            return responseMapper.toResponse(event);
        }

        rewriteOrder(eventId, images, requestedOrder);
        Event reordered = eventRepository.findWithCityById(eventId)
                .orElseThrow(EventNotFoundException::new);
        return responseMapper.toResponse(reordered);
    }

    /**
     * Removes every variant file for the given keys. Called after the owning rows have committed;
     * a file failure is logged and never turns a completed database change into an error.
     */
    public void removeStoredFiles(List<String> objectKeys) {
        Objects.requireNonNull(objectKeys, "objectKeys").forEach(this::deleteFilesBestEffort);
    }

    private EventImageResponse persistImage(Long eventId,
                                            Long userId,
                                            ProcessedImage processed,
                                            String objectKey) {
        EventImageResponse response = transactionTemplate.execute(status -> {
            Event event = eventRepository.findWithImagesByIdForUpdate(eventId)
                    .orElseThrow(EventNotFoundException::new);
            eventAccess.requireOwner(event, userId);
            short position = nextFreePosition(event);

            EventImage image = EventImage.builder()
                    .event(event)
                    .objectKey(objectKey)
                    .position(position)
                    .width(processed.width())
                    .height(processed.height())
                    .createdAt(Instant.now())
                    .build();
            eventImageRepository.saveAndFlush(image);
            return responseMapper.toImageResponse(image);
        });
        return Objects.requireNonNull(response, "addImage transaction returned no result");
    }

    private void requireImageSlot(Long eventId, Long userId) {
        readOnlyTransactionTemplate.executeWithoutResult(status -> {
            Event event = eventRepository.findWithImagesById(eventId)
                    .orElseThrow(EventNotFoundException::new);
            eventAccess.requireOwner(event, userId);
            nextFreePosition(event);
        });
    }

    /**
     * A reorder on a full event is a permutation with no free position: any single-row move would
     * transiently duplicate an {@code (event_id, position)} value, and the CHECK rejects a
     * high-offset trick because positions must stay in 1..3. Free every slot by deleting the rows,
     * then re-insert them with their original ids in the requested order.
     */
    private void rewriteOrder(Long eventId, List<EventImage> images, List<Long> requestedOrder) {
        Map<Long, EventImage> byId = images.stream()
                .collect(Collectors.toMap(EventImage::getId, Function.identity()));

        eventImageRepository.deleteAllByEventId(eventId);
        for (int index = 0; index < requestedOrder.size(); index++) {
            EventImage image = byId.get(requestedOrder.get(index));
            eventImageRepository.insertWithId(
                    image.getId(),
                    eventId,
                    image.getObjectKey(),
                    (short) (index + 1),
                    image.getWidth(),
                    image.getHeight(),
                    image.getCreatedAt());
        }
    }

    private static EventImage requireImage(Event event, Long imageId) {
        return event.getImages().stream()
                .filter(candidate -> candidate.getId().equals(imageId))
                .findFirst()
                .orElseThrow(EventImageNotFoundException::new);
    }

    private static short nextFreePosition(Event event) {
        Set<Short> used = event.getImages().stream()
                .map(EventImage::getPosition)
                .collect(Collectors.toSet());
        for (short position = 1; position <= MAX_IMAGES; position++) {
            if (!used.contains(position)) {
                return position;
            }
        }
        throw new EventImageLimitException(MAX_IMAGES);
    }

    /**
     * Compacts the remaining images back onto positions 1..N in their existing order. The caller
     * has already flushed the delete, so the lowest free slot is available; walking upwards means
     * each move targets a slot the previous move vacated.
     */
    private void renumberImages(Event event) {
        List<EventImage> remaining = imagesByPosition(event);
        short position = 1;
        for (EventImage image : remaining) {
            if (image.getPosition() != position) {
                image.setPosition(position);
                eventImageRepository.saveAndFlush(image);
            }
            position++;
        }
    }

    private static List<EventImage> imagesByPosition(Event event) {
        return event.getImages().stream()
                .sorted(Comparator.comparingInt(EventImage::getPosition))
                .toList();
    }

    private void deleteFilesBestEffort(String objectKey) {
        try {
            imageStorage.deleteAll(objectKey);
        } catch (MediaStorageException | InvalidMediaKeyException ex) {
            log.error("Could not delete image files for {}; database work has already completed",
                    objectKey, ex);
        }
    }
}
