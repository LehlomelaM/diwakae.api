package co.za.diwakae.event;

import co.za.diwakae.city.City;
import co.za.diwakae.city.CityRepository;
import co.za.diwakae.event.dto.EventPatchRequest;
import co.za.diwakae.event.dto.EventRequest;
import co.za.diwakae.event.dto.EventResponse;
import co.za.diwakae.genre.Genre;
import co.za.diwakae.genre.GenreRepository;
import co.za.diwakae.user.UserAccountService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Event writes and the single-event read: create, partial update, delete and detail.
 *
 * <p>The public feed lives in {@link EventFeedService}; the image lifecycle lives in
 * {@link EventImageService}; ownership checks live in {@link EventAccess}; response mapping lives
 * in {@link EventResponseMapper}. This class owns only the event row's own business rules.</p>
 */
@Service
public class EventService {

    private static final ZoneOffset SAST = ZoneOffset.ofHours(2);
    private static final int MAX_GENRES = 3;

    private final EventRepository eventRepository;
    private final CityRepository cityRepository;
    private final GenreRepository genreRepository;
    private final UserAccountService userAccountService;
    private final EventAccess eventAccess;
    private final EventResponseMapper responseMapper;
    private final EventImageService eventImageService;
    private final TransactionTemplate transactionTemplate;

    public EventService(EventRepository eventRepository,
                        CityRepository cityRepository,
                        GenreRepository genreRepository,
                        UserAccountService userAccountService,
                        EventAccess eventAccess,
                        EventResponseMapper responseMapper,
                        EventImageService eventImageService,
                        PlatformTransactionManager transactionManager) {
        this.eventRepository = Objects.requireNonNull(eventRepository, "eventRepository");
        this.cityRepository = Objects.requireNonNull(cityRepository, "cityRepository");
        this.genreRepository = Objects.requireNonNull(genreRepository, "genreRepository");
        this.userAccountService = Objects.requireNonNull(
                userAccountService, "userAccountService");
        this.eventAccess = Objects.requireNonNull(eventAccess, "eventAccess");
        this.responseMapper = Objects.requireNonNull(responseMapper, "responseMapper");
        this.eventImageService = Objects.requireNonNull(eventImageService, "eventImageService");
        this.transactionTemplate = new TransactionTemplate(
                Objects.requireNonNull(transactionManager, "transactionManager"));
    }

    @Transactional
    public EventResponse createEvent(EventRequest request, Long userId) {
        requireAccount(userId);
        eventAccess.requireVenueOwned(request.venueId(), userId);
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
        attachGenres(event, genres);

        return responseMapper.toResponse(eventRepository.save(event));
    }

    /** Public detail view used for direct links and by the venue edit form. */
    @Transactional(readOnly = true)
    public EventResponse getEvent(Long eventId) {
        Event event = eventRepository.findWithCityById(eventId)
                .orElseThrow(EventNotFoundException::new);
        return responseMapper.toResponse(event);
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
        eventAccess.requireOwnerOrHide(event, userId);
        applyPatch(event, request);
        return responseMapper.toResponse(event);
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
                    eventAccess.requireOwnerOrHide(event, userId);
                    List<String> keys = event.getImages().stream()
                            .map(EventImage::getObjectKey)
                            .toList();
                    eventRepository.delete(event);
                    eventRepository.flush();
                    return keys;
                }),
                "deleteEvent transaction returned no result");

        eventImageService.removeStoredFiles(objectKeys);
    }

    private void applyPatch(Event event, EventPatchRequest request) {
        if (request.title() != null) {
            applyTitle(event, request.title());
        }
        if (request.description() != null) {
            event.setDescription(request.description());
        }
        if (request.eventDate() != null) {
            applyDate(event, request.eventDate());
        }
        if (request.cityId() != null) {
            event.setCity(cityById(request.cityId()));
        }
        if (request.genreIds() != null) {
            replaceGenres(event, resolveGenres(request.genreIds()));
        }
    }

    private static void applyTitle(Event event, String title) {
        if (title.isBlank()) {
            throw new InvalidEventException("title: must not be blank");
        }
        event.setTitle(title);
    }

    private static void applyDate(Event event, OffsetDateTime eventDate) {
        requireFutureDate(eventDate);
        event.setEventDate(toSast(eventDate));
    }

    private static void attachGenres(Event event, List<Genre> genres) {
        for (int i = 0; i < genres.size(); i++) {
            event.getGenres().add(EventGenre.builder()
                    .event(event)
                    .genre(genres.get(i))
                    .position(i + 1)
                    .build());
        }
    }

    private void replaceGenres(Event event, List<Genre> genres) {
        event.getGenres().clear();
        // Flush the orphan deletes before inserting the replacements: event_genres is unique on
        // (event_id, position) and (event_id, genre_id), and Hibernate may otherwise insert the new
        // links before deleting the old ones and collide with the rows being replaced.
        eventRepository.saveAndFlush(event);
        attachGenres(event, genres);
    }

    private List<Genre> resolveGenres(List<Long> genreIds) {
        validateGenreIds(genreIds);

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

    private static void validateGenreIds(List<Long> genreIds) {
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
    }

    private void requireAccount(Long userId) {
        userAccountService.findById(userId)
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

    private static OffsetDateTime toSast(OffsetDateTime dateTime) {
        return dateTime.withOffsetSameInstant(SAST);
    }
}
