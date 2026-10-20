package co.za.diwakae.event;

import co.za.diwakae.city.City;
import co.za.diwakae.city.CityRepository;
import co.za.diwakae.city.CityService;
import co.za.diwakae.event.dto.EventDateRangeResponse;
import co.za.diwakae.event.dto.EventFiltersResponse;
import co.za.diwakae.event.dto.EventGenreResponse;
import co.za.diwakae.event.dto.EventImageResponse;
import co.za.diwakae.event.dto.EventRequest;
import co.za.diwakae.event.dto.EventResponse;
import co.za.diwakae.event.dto.ImageVariantResponse;
import co.za.diwakae.event.image.ImageProcessor;
import co.za.diwakae.event.image.ImageStorage;
import co.za.diwakae.event.image.ImageVariantPolicy;
import co.za.diwakae.event.image.MediaUrlBuilder;
import co.za.diwakae.event.image.ProcessedImage;
import co.za.diwakae.genre.Genre;
import co.za.diwakae.genre.GenreRepository;
import co.za.diwakae.genre.GenreService;
import co.za.diwakae.user.User;
import co.za.diwakae.user.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class EventService {

    private static final Logger log = LoggerFactory.getLogger(EventService.class);

    private static final ZoneOffset SAST = ZoneOffset.ofHours(2);
    private static final int MAX_GENRES = 3;
    private static final int MAX_IMAGES = 3;
    private static final String IMAGE_LIMIT_MESSAGE = "An event may have at most " + MAX_IMAGES + " images";
    private static final int MAX_PAGE_SIZE = 50;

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
                        PlatformTransactionManager transactionManager) {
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
        this.transactionTemplate = new TransactionTemplate(transactionManager);
        this.readOnlyTransactionTemplate = new TransactionTemplate(transactionManager);
        this.readOnlyTransactionTemplate.setReadOnly(true);
    }

    @Transactional
    public EventResponse createEvent(EventRequest request, Long venueId) {
        User venue = userRepository.findById(venueId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authenticated venue not found"));
        if (request.eventDate().isBefore(OffsetDateTime.now())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "eventDate must be in the future");
        }
        City city = cityById(request.cityId());
        List<Genre> genres = resolveGenres(request.genreIds());

        Event event = Event.builder()
                .venue(venue)
                .title(request.title())
                .description(request.description())
                .eventDate(request.eventDate().withOffsetSameInstant(SAST))
                .city(city)
                .build();

        for (int i = 0; i < genres.size(); i++) {
            event.getGenres().add(EventGenre.builder()
                    .event(event)
                    .genre(genres.get(i))
                    .position(i + 1)
                    .build());
        }

        return toResponse(eventRepository.save(event));
    }

    @Transactional(readOnly = true)
    public Page<EventResponse> getEvents(int page, int size, EventFilter filter) {
        int safePage = Math.max(page, 0);
        int safeSize = Math.min(Math.max(size, 1), MAX_PAGE_SIZE);
        PageRequest pageRequest = PageRequest.of(safePage, safeSize, Sort.by("eventDate").ascending());
        Specification<Event> specification = Specification.where(filter.toSpecification());
        return eventRepository.findAll(specification, pageRequest).map(this::toResponse);
    }

    public EventImageResponse addImage(Long eventId, MultipartFile file, Long venueId) {
        // Phase 1: a short read-only check so an unauthorised caller or a full event never pays
        // for decoding/resizing/disk writes. Only simple values are needed from this transaction.
        requireImageSlot(eventId, venueId);

        // Phase 2: processing and disk writes happen outside any database transaction.
        ProcessedImage processed = imageProcessor.process(file);
        String objectKey = imageStorage.store(eventId, processed.variants());

        try {
            // Phase 3: lock the event row, re-check ownership/capacity and insert in one short
            // transaction. The lock serializes concurrent uploads for the same event.
            EventImageResponse response = transactionTemplate.execute(status -> {
                Event event = eventRepository.findWithImagesByIdForUpdate(eventId)
                        .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Event not found"));
                requireOwner(event, venueId);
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
            if (response == null) {
                throw new ResponseStatusException(HttpStatus.INTERNAL_SERVER_ERROR,
                        "Could not persist the event image");
            }
            return response;
        } catch (RuntimeException ex) {
            // The database transaction (including its commit) has failed, or there was no free
            // slot after the re-check: remove the files written in phase 2, best-effort.
            deleteImageFilesBestEffort(objectKey);
            throw ex;
        }
    }

    public void deleteImage(Long eventId, Long imageId, Long venueId) {
        String objectKey = transactionTemplate.execute(status -> {
            Event event = eventRepository.findWithImagesById(eventId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Event not found"));
            requireOwner(event, venueId);

            EventImage image = event.getImages().stream()
                    .filter(candidate -> candidate.getId().equals(imageId))
                    .findFirst()
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Event image not found"));

            event.getImages().remove(image);
            eventImageRepository.delete(image);
            eventImageRepository.flush();
            return image.getObjectKey();
        });

        // The row delete has committed; files are removed afterwards, best-effort. A failure here
        // must not roll the transaction back or fail the request (the row is already gone).
        if (objectKey != null) {
            deleteImageFilesBestEffort(objectKey);
        }
    }

    private void requireImageSlot(Long eventId, Long venueId) {
        readOnlyTransactionTemplate.executeWithoutResult(status -> {
            Event event = eventRepository.findWithImagesById(eventId)
                    .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Event not found"));
            requireOwner(event, venueId);
            nextFreePosition(event);
        });
    }

    private void deleteImageFilesBestEffort(String objectKey) {
        try {
            imageStorage.deleteAll(objectKey);
        } catch (RuntimeException ex) {
            log.error("Could not delete event image files for {}; database work has already completed",
                    objectKey, ex);
        }
    }

    private void requireOwner(Event event, Long venueId) {
        if (venueId == null || event.getVenue() == null || !event.getVenue().getId().equals(venueId)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You do not own this event");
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
        throw new ResponseStatusException(HttpStatus.BAD_REQUEST, IMAGE_LIMIT_MESSAGE);
    }

    @Transactional(readOnly = true)
    public EventFiltersResponse getFilters() {
        return new EventFiltersResponse(
                genreService.getGenres(),
                cityService.getCities(),
                dateRange());
    }

    private EventDateRangeResponse dateRange() {
        OffsetDateTime from = eventRepository.findMinEventDate();
        OffsetDateTime to = eventRepository.findMaxEventDate();
        if (from == null && to == null) {
            return null;
        }
        return new EventDateRangeResponse(normalize(from), normalize(to));
    }

    private List<Genre> resolveGenres(List<Long> genreIds) {
        // Bean Validation (@NotEmpty on EventRequest) catches this at the controller first; this guard
        // is defense-in-depth so directory callers cannot create a genre-less event either.
        if (genreIds == null || genreIds.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "An event must have at least one genre");
        }
        if (genreIds.size() > MAX_GENRES) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "An event may have at most " + MAX_GENRES + " genres");
        }
        if (new HashSet<>(genreIds).size() != genreIds.size()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Duplicate genre ids are not allowed");
        }

        Map<Long, Genre> byId = genreRepository.findAllById(genreIds).stream()
                .collect(Collectors.toMap(Genre::getId, Function.identity()));

        List<Genre> ordered = new ArrayList<>(genreIds.size());
        for (Long genreId : genreIds) {
            Genre genre = byId.get(genreId);
            if (genre == null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown genre id: " + genreId);
            }
            ordered.add(genre);
        }
        return ordered;
    }

    private City cityById(Long cityId) {
        return cityRepository.findById(cityId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown city id: " + cityId));
    }

    private EventResponse toResponse(Event event) {
        User venue = event.getVenue();
        City city = event.getCity();

        List<EventGenreResponse> genres = event.getGenres().stream()
                .sorted(Comparator.comparingInt(EventGenre::getPosition))
                .map(link -> new EventGenreResponse(
                        link.getGenre().getId(),
                        link.getGenre().getName(),
                        link.getPosition()))
                .toList();

        EventGenreResponse mainGenre = genres.stream()
                .filter(genre -> genre.position() == 1)
                .findFirst()
                .orElse(null);

        List<EventImageResponse> images = event.getImages() == null
                ? List.of()
                : event.getImages().stream()
                        .sorted(Comparator.comparingInt(EventImage::getPosition))
                        .map(this::toImageResponse)
                        .toList();

        return new EventResponse(
                event.getId(),
                event.getTitle(),
                event.getDescription(),
                event.getEventDate().withOffsetSameInstant(SAST),
                city.getId(),
                city.getName(),
                venue.getId(),
                venue.getEmail(),
                venue.getName(),
                genres,
                mainGenre,
                images);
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

    private OffsetDateTime normalize(OffsetDateTime dateTime) {
        return dateTime == null ? null : dateTime.withOffsetSameInstant(SAST);
    }
}
