package co.za.diwakae.event;

import co.za.diwakae.city.City;
import co.za.diwakae.city.CityRepository;
import co.za.diwakae.city.CityService;
import co.za.diwakae.event.dto.EventDateRangeResponse;
import co.za.diwakae.event.dto.EventFiltersResponse;
import co.za.diwakae.event.dto.EventGenreResponse;
import co.za.diwakae.event.dto.EventImageResponse;
import co.za.diwakae.event.dto.EventPatchRequest;
import co.za.diwakae.event.dto.EventRequest;
import co.za.diwakae.event.dto.EventResponse;
import co.za.diwakae.event.dto.ImageVariantResponse;
import co.za.diwakae.event.image.ImageNamespace;
import co.za.diwakae.event.image.ImageProcessor;
import co.za.diwakae.event.image.ImageStorage;
import co.za.diwakae.event.image.ImageVariantPolicy;
import co.za.diwakae.event.image.InvalidMediaKeyException;
import co.za.diwakae.event.image.MediaStorageException;
import co.za.diwakae.event.image.MediaUrlBuilder;
import co.za.diwakae.event.image.ProcessedImage;
import co.za.diwakae.genre.Genre;
import co.za.diwakae.genre.GenreRepository;
import co.za.diwakae.genre.GenreService;
import co.za.diwakae.user.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class EventService {

    private static final Logger log = LoggerFactory.getLogger(EventService.class);

    private static final ZoneOffset SAST = ZoneOffset.ofHours(2);
    private static final int MAX_GENRES = 3;
    private static final int MAX_IMAGES = 3;
    private static final int MIN_PAGE_SIZE = 1;
    private static final int MAX_PAGE_SIZE = 100;
    private static final String IMAGE_LIMIT_MESSAGE = "An event may have at most " + MAX_IMAGES + " images";

    private final EventRepository eventRepository;
    private final EventImageRepository eventImageRepository;
    private final UserRepository userRepository;
    private final CityRepository cityRepository;
    private final GenreRepository genreRepository;
    private final CityService cityService;
    private final GenreService genreService;
    private final ImageProcessor imageProcessor;
    private final ImageStorage imageStorage;
    private final MediaUrlBuilder mediaUrlBuilder;
    private final Optional<VenueSummaryProvider> venueSummaryProvider;
    private final TransactionTemplate transactionTemplate;
    private final TransactionTemplate readOnlyTransactionTemplate;

    public EventService(EventRepository eventRepository,
                        EventImageRepository eventImageRepository,
                        UserRepository userRepository,
                        CityRepository cityRepository,
                        GenreRepository genreRepository,
                        CityService cityService,
                        GenreService genreService,
                        ImageProcessor imageProcessor,
                        ImageStorage imageStorage,
                        MediaUrlBuilder mediaUrlBuilder,
                        PlatformTransactionManager transactionManager,
                        Optional<VenueSummaryProvider> venueSummaryProvider) {
        this.eventRepository = eventRepository;
        this.eventImageRepository = eventImageRepository;
        this.userRepository = userRepository;
        this.cityRepository = cityRepository;
        this.genreRepository = genreRepository;
        this.cityService = cityService;
        this.genreService = genreService;
        this.imageProcessor = imageProcessor;
        this.imageStorage = imageStorage;
        this.mediaUrlBuilder = mediaUrlBuilder;
        this.venueSummaryProvider = venueSummaryProvider;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.readOnlyTransactionTemplate = new TransactionTemplate(transactionManager);
        this.readOnlyTransactionTemplate.setReadOnly(true);
    }

    @Transactional
    public EventResponse createEvent(EventRequest request, Long userId) {
        requireAccount(userId);
        requireVenueOwned(request.venueId(), userId);
        requireFutureDate(request.eventDate());
        City city = cityById(request.cityId());
        List<Genre> genres = resolveGenres(request.genreIds());

        Event event = Event.builder()
                .venueProfileId(request.venueId())
                .title(request.title())
                .description(request.description())
                .eventDate(toSast(request.eventDate()))
                .city(city)
                .build();

        for (int i = 0; i < genres.size(); i++) {
            event.getGenres().add(EventGenre.builder()
                    .event(event)
                    .genre(genres.get(i))
                    .position(i + 1)
                    .build());
        }

        return toResponse(eventRepository.save(event), venueSummaries(List.of(event)));
    }

    /** Public detail view used for direct links and by the venue edit form. */
    @Transactional(readOnly = true)
    public EventResponse getEvent(Long eventId) {
        Event event = eventRepository.findWithCityById(eventId)
                .orElseThrow(EventNotFoundException::new);
        return toResponse(event, venueSummaries(List.of(event)));
    }

    /**
     * Partial update: an absent field keeps its current value, a present field is validated exactly
     * like creation. The owner check answers 404 for an event owned by another account's venue page
     * so the endpoint never confirms that an event the caller cannot change exists.
     */
    @Transactional
    public EventResponse updateEvent(Long eventId, EventPatchRequest request, Long userId) {
        Event event = eventRepository.findWithCityById(eventId)
                .orElseThrow(EventNotFoundException::new);
        requireOwnerOrHide(event, userId);

        if (request.title() != null) {
            if (request.title().isBlank()) {
                throw new InvalidEventException("title: must not be blank");
            }
            event.setTitle(request.title());
        }
        if (request.description() != null) {
            event.setDescription(request.description());
        }
        if (request.eventDate() != null) {
            requireFutureDate(request.eventDate());
            event.setEventDate(toSast(request.eventDate()));
        }
        if (request.cityId() != null) {
            event.setCity(cityById(request.cityId()));
        }
        if (request.genreIds() != null) {
            replaceGenres(event, resolveGenres(request.genreIds()));
        }

        return toResponse(event, venueSummaries(List.of(event)));
    }

    /**
     * Hard delete of the row, then removal of the image files.
     *
     * <p>Order is deliberate: the database commit comes first, file deletion second and best-effort.
     * If files were removed first and the row delete then rolled back, the surviving rows would point
     * at missing images - a broken feed. Failing the other way leaves orphaned files on a disk that
     * nginx can no longer reach through any row, which is logged and harmless; the client still gets
     * 204 because the event really is gone.</p>
     */
    public void deleteEvent(Long eventId, Long userId) {
        List<String> objectKeys = Objects.requireNonNull(
                transactionTemplate.execute(status -> {
                    Event event = eventRepository.findWithImagesById(eventId)
                            .orElseThrow(EventNotFoundException::new);
                    requireOwnerOrHide(event, userId);
                    List<String> keys = event.getImages().stream()
                            .map(EventImage::getObjectKey)
                            .toList();
                    eventRepository.delete(event);
                    eventRepository.flush();
                    return keys;
                }),
                "deleteEvent transaction returned no result");

        // The delete has committed; a file that cannot be removed must not turn a completed delete
        // into a 500, so each key is handled best-effort and the failure is logged.
        objectKeys.forEach(this::deleteImageFilesBestEffort);
    }

    @Transactional(readOnly = true)
    public Page<EventResponse> getEvents(int page, int size, EventFilter filter) {
        Specification<Event> specification = Specification.where(filter.toSpecification());
        Page<Event> events = eventRepository.findAll(specification, pageable(page, size));
        return mapPage(events);
    }

    /** A venue page's public events, past and future, ordered by event date. */
    @Transactional(readOnly = true)
    public Page<EventResponse> getEventsForVenueProfile(Long venueProfileId, int page, int size) {
        Page<Event> events = eventRepository.findByVenueProfileId(venueProfileId, pageable(page, size));
        return mapPage(events);
    }

    public EventImageResponse addImage(Long eventId, MultipartFile file, Long userId) {
        // Phase 1: a short read-only check so an unauthorised caller or a full event never pays
        // for decoding/resizing/disk writes. Only simple values are needed from this transaction.
        requireImageSlot(eventId, userId);

        // Phase 2: processing and disk writes happen outside any database transaction.
        ProcessedImage processed = imageProcessor.process(file);
        String objectKey = imageStorage.store(ImageNamespace.EVENTS, eventId, processed.variants());

        try {
            // Phase 3: lock the event row, re-check ownership/capacity and insert in one short
            // transaction. The lock serializes concurrent uploads for the same event.
            EventImageResponse response = transactionTemplate.execute(status -> {
                Event event = eventRepository.findWithImagesByIdForUpdate(eventId)
                        .orElseThrow(EventNotFoundException::new);
                requireOwner(event, userId);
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
                return toImageResponse(image);
            });
            return Objects.requireNonNull(response, "addImage transaction returned no result");
        } catch (RuntimeException ex) {
            // The database transaction (including its commit) has failed, or there was no free
            // slot after the re-check: remove the files written in phase 2, best-effort.
            deleteImageFilesBestEffort(objectKey);
            throw ex;
        }
    }

    public void deleteImage(Long eventId, Long imageId, Long userId) {
        String objectKey = Objects.requireNonNull(
                transactionTemplate.execute(status -> {
                    Event event = eventRepository.findWithImagesById(eventId)
                            .orElseThrow(EventNotFoundException::new);
                    requireOwner(event, userId);

                    EventImage image = event.getImages().stream()
                            .filter(candidate -> candidate.getId().equals(imageId))
                            .findFirst()
                            .orElseThrow(EventImageNotFoundException::new);

                    event.getImages().remove(image);
                    eventImageRepository.delete(image);
                    // Flush first: the row must leave the unique (event_id, position) index before
                    // the remaining rows can move down into its slot.
                    eventImageRepository.flush();
                    renumberImages(event);
                    return image.getObjectKey();
                }),
                "deleteImage transaction returned no result");

        // The row delete has committed; files are removed afterwards, best-effort. A failure here
        // must not roll the transaction back or fail the request (the row is already gone).
        deleteImageFilesBestEffort(objectKey);
    }

    /**
     * Replaces the event's image order with {@code imageIds}.
     *
     * <p>The list must name every image of this event exactly once; empty, duplicate, short, long or
     * foreign lists are rejected with 400. Position {@code 1} becomes the event's cover image.
     * Another account's event is a 404.</p>
     */
    @Transactional
    public EventResponse reorderImages(Long eventId, Long userId, List<Long> imageIds) {
        Event event = eventRepository.findWithImagesById(eventId)
                .orElseThrow(EventNotFoundException::new);
        requireOwnerOrHide(event, userId);
        List<EventImage> images = imagesByPosition(event);
        List<Long> requestedOrder = validateImageOrder(imageIds, images);

        if (requestedOrder.equals(images.stream().map(EventImage::getId).toList())) {
            return toResponse(event, venueSummaries(List.of(event)));
        }

        Map<Long, EventImage> byId = images.stream()
                .collect(Collectors.toMap(EventImage::getId, Function.identity()));

        // A reorder on a full event is a permutation with no free position: any single-row move
        // would transiently duplicate an (event_id, position) value, and the CHECK rejects the
        // usual high-offset trick because positions must stay in 1..3. Free every slot by deleting
        // the rows, then re-insert them with their original ids in the requested order.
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

        Event reordered = eventRepository.findWithCityById(eventId)
                .orElseThrow(EventNotFoundException::new);
        return toResponse(reordered, venueSummaries(List.of(reordered)));
    }

    @Transactional(readOnly = true)
    public EventFiltersResponse getFilters() {
        return new EventFiltersResponse(
                genreService.getGenres(),
                cityService.getCities(),
                dateRange().orElse(null));
    }

    private void requireImageSlot(Long eventId, Long userId) {
        readOnlyTransactionTemplate.executeWithoutResult(status -> {
            Event event = eventRepository.findWithImagesById(eventId)
                    .orElseThrow(EventNotFoundException::new);
            requireOwner(event, userId);
            nextFreePosition(event);
        });
    }

    private void deleteImageFilesBestEffort(String objectKey) {
        try {
            imageStorage.deleteAll(objectKey);
        } catch (MediaStorageException | InvalidMediaKeyException ex) {
            log.error("Could not delete image files for {}; database work has already completed",
                    objectKey, ex);
        }
    }

    private void requireOwner(Event event, Long userId) {
        if (!isOwnedBy(event.getVenueProfileId(), userId)) {
            throw new EventForbiddenException();
        }
    }

    /** Same check as {@link #requireOwner}, but a stranger is told the event does not exist. */
    private void requireOwnerOrHide(Event event, Long userId) {
        if (!isOwnedBy(event.getVenueProfileId(), userId)) {
            throw new EventNotFoundException();
        }
    }

    /**
     * Ownership lives in the venue feature. Without a provider no venue page can be proven to
     * belong to the caller, so the check fails closed rather than letting an unverifiable write
     * through.
     */
    private boolean isOwnedBy(Long venueProfileId, Long userId) {
        if (venueProfileId == null || userId == null) {
            return false;
        }
        return venueSummaryProvider
                .map(provider -> provider.isOwnedBy(venueProfileId, userId))
                .orElse(false);
    }

    private void requireVenueOwned(Long venueProfileId, Long userId) {
        if (!isOwnedBy(venueProfileId, userId)) {
            throw new VenueNotOwnedException();
        }
    }

    private short nextFreePosition(Event event) {
        Set<Short> used = event.getImages().stream()
                .map(EventImage::getPosition)
                .collect(Collectors.toSet());
        for (short position = 1; position <= MAX_IMAGES; position++) {
            if (!used.contains(position)) {
                return position;
            }
        }
        throw new InvalidEventException(IMAGE_LIMIT_MESSAGE);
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

    private static List<Long> validateImageOrder(List<Long> imageIds, List<EventImage> images) {
        if (imageIds == null || imageIds.isEmpty()) {
            throw new InvalidEventImageOrderException("imageIds: must not be empty");
        }
        if (imageIds.stream().anyMatch(Objects::isNull)) {
            throw new InvalidEventImageOrderException("imageIds: must not contain null");
        }
        if (new HashSet<>(imageIds).size() != imageIds.size()) {
            throw new InvalidEventImageOrderException("imageIds: must not contain duplicates");
        }
        if (imageIds.size() != images.size()) {
            throw new InvalidEventImageOrderException(
                    "imageIds: must list exactly " + images.size() + " image(s)");
        }

        Set<Long> ownedIds = images.stream()
                .map(EventImage::getId)
                .collect(Collectors.toSet());
        if (!ownedIds.equals(Set.copyOf(imageIds))) {
            throw new InvalidEventImageOrderException(
                    "imageIds: must list only this event's images");
        }
        return List.copyOf(imageIds);
    }

    private Pageable pageable(int page, int size) {
        if (page < 0) {
            throw new InvalidPaginationException("page must be 0 or greater");
        }
        if (size < MIN_PAGE_SIZE || size > MAX_PAGE_SIZE) {
            throw new InvalidPaginationException(
                    "size must be between " + MIN_PAGE_SIZE + " and " + MAX_PAGE_SIZE);
        }
        return PageRequest.of(page, size, Sort.by("eventDate").ascending());
    }

    private Page<EventResponse> mapPage(Page<Event> events) {
        Map<Long, VenueSummary> summaries = venueSummaries(events.getContent());
        return events.map(event -> toResponse(event, summaries));
    }

    /**
     * One profile lookup per page, never per event. Without an implementation the map is empty and
     * every event still maps, with no venue name or profile image.
     */
    private Map<Long, VenueSummary> venueSummaries(List<Event> events) {
        if (events.isEmpty()) {
            return Map.of();
        }
        Set<Long> venueProfileIds = events.stream()
                .map(Event::getVenueProfileId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (venueProfileIds.isEmpty()) {
            return Map.of();
        }
        return venueSummaryProvider
                .map(provider -> Objects.requireNonNull(
                        provider.summariesFor(venueProfileIds),
                        "VenueSummaryProvider returned no map"))
                .orElseGet(() -> Map.of());
    }

    /** Returns the earliest/latest event date; empty when the table is empty. */
    private Optional<EventDateRangeResponse> dateRange() {
        OffsetDateTime from = eventRepository.findMinEventDate();
        OffsetDateTime to = eventRepository.findMaxEventDate();
        if (from == null || to == null) {
            return Optional.empty();
        }
        return Optional.of(new EventDateRangeResponse(toSast(from), toSast(to)));
    }

    private List<Genre> resolveGenres(List<Long> genreIds) {
        // Bean Validation (@NotEmpty on EventRequest) catches this at the controller first; this guard
        // is defense-in-depth so directory callers cannot create a genre-less event either.
        if (genreIds == null || genreIds.isEmpty()) {
            throw new InvalidEventException("An event must have at least one genre");
        }
        if (genreIds.size() > MAX_GENRES) {
            throw new InvalidEventException("An event may have at most " + MAX_GENRES + " genres");
        }
        if (new HashSet<>(genreIds).size() != genreIds.size()) {
            throw new InvalidEventException("Duplicate genre ids are not allowed");
        }

        Map<Long, Genre> byId = genreRepository.findAllById(genreIds).stream()
                .collect(Collectors.toMap(Genre::getId, Function.identity()));

        List<Genre> ordered = new ArrayList<>(genreIds.size());
        for (Long genreId : genreIds) {
            Genre genre = byId.get(genreId);
            if (genre == null) {
                throw new InvalidEventException("Unknown genre id: " + genreId);
            }
            ordered.add(genre);
        }
        return ordered;
    }

    private void replaceGenres(Event event, List<Genre> genres) {
        event.getGenres().clear();
        // Flush the orphan deletes before inserting the replacements: event_genres is unique on
        // (event_id, position) and (event_id, genre_id), and Hibernate may otherwise insert the new
        // links before deleting the old ones and collide with the rows being replaced.
        eventRepository.saveAndFlush(event);
        for (int i = 0; i < genres.size(); i++) {
            event.getGenres().add(EventGenre.builder()
                    .event(event)
                    .genre(genres.get(i))
                    .position(i + 1)
                    .build());
        }
    }

    private void requireAccount(Long userId) {
        userRepository.findById(userId)
                .orElseThrow(VenueAccountMissingException::new);
    }

    private City cityById(Long cityId) {
        return cityRepository.findById(cityId)
                .orElseThrow(() -> new InvalidEventException("Unknown city id: " + cityId));
    }

    private static void requireFutureDate(OffsetDateTime eventDate) {
        if (eventDate.isBefore(OffsetDateTime.now())) {
            throw new InvalidEventException("eventDate must be in the future");
        }
    }

    private EventResponse toResponse(Event event, Map<Long, VenueSummary> summaries) {
        City city = event.getCity();
        Optional<VenueSummary> summary =
                Optional.ofNullable(summaries.get(event.getVenueProfileId()));

        List<EventGenreResponse> genres = event.getGenres().stream()
                .sorted(Comparator.comparingInt(EventGenre::getPosition))
                .map(link -> new EventGenreResponse(
                        link.getGenre().getId(),
                        link.getGenre().getName(),
                        link.getPosition()))
                .toList();

        return new EventResponse(
                event.getId(),
                event.getTitle(),
                event.getDescription(),
                toSast(event.getEventDate()),
                city.getId(),
                city.getName(),
                event.getVenueProfileId(),
                summary.map(VenueSummary::name).orElse(null),
                summary.map(VenueSummary::imageUrl).orElse(null),
                genres,
                mainGenre(genres),
                images(event));
    }

    /**
     * The position-1 genre, which every event created through this service has. A row without
     * genres cannot honour the response contract, so it fails loudly instead of returning a null the
     * client would have to special-case.
     */
    private static EventGenreResponse mainGenre(List<EventGenreResponse> genres) {
        return genres.stream()
                .filter(genre -> genre.position() == 1)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException(
                        "Event data is inconsistent: an event without genres cannot be mapped"));
    }

    private List<EventImageResponse> images(Event event) {
        return event.getImages().stream()
                .sorted(Comparator.comparingInt(EventImage::getPosition))
                .map(this::toImageResponse)
                .toList();
    }

    private EventImageResponse toImageResponse(EventImage image) {
        List<ImageVariantResponse> variants = ImageVariantPolicy.specs(image.getWidth(), image.getHeight())
                .stream()
                .map(spec -> new ImageVariantResponse(
                        spec.size(),
                        mediaUrlBuilder.url(image.getObjectKey(), spec.width()),
                        spec.width(),
                        spec.height()))
                .toList();
        return new EventImageResponse(
                image.getId(),
                image.getPosition(),
                image.getWidth(),
                image.getHeight(),
                variants);
    }

    private static OffsetDateTime toSast(OffsetDateTime dateTime) {
        return dateTime.withOffsetSameInstant(SAST);
    }
}
