package co.za.diwakae.event;

import co.za.diwakae.city.City;
import co.za.diwakae.city.CityRepository;
import co.za.diwakae.city.CityService;
import co.za.diwakae.event.dto.EventDateRangeResponse;
import co.za.diwakae.event.dto.EventFiltersResponse;
import co.za.diwakae.event.dto.EventGenreResponse;
import co.za.diwakae.event.dto.EventRequest;
import co.za.diwakae.event.dto.EventResponse;
import co.za.diwakae.genre.Genre;
import co.za.diwakae.genre.GenreRepository;
import co.za.diwakae.genre.GenreService;
import co.za.diwakae.user.User;
import co.za.diwakae.user.UserRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class EventService {

    private static final ZoneOffset SAST = ZoneOffset.ofHours(2);
    private static final int MAX_GENRES = 3;
    private static final int MAX_PAGE_SIZE = 50;

    private final EventRepository eventRepository;
    private final UserRepository userRepository;
    private final CityRepository cityRepository;
    private final GenreRepository genreRepository;
    private final CityService cityService;
    private final GenreService genreService;

    public EventService(EventRepository eventRepository,
                        UserRepository userRepository,
                        CityRepository cityRepository,
                        GenreRepository genreRepository,
                        CityService cityService,
                        GenreService genreService) {
        this.eventRepository = eventRepository;
        this.userRepository = userRepository;
        this.cityRepository = cityRepository;
        this.genreRepository = genreRepository;
        this.cityService = cityService;
        this.genreService = genreService;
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
                mainGenre);
    }

    private OffsetDateTime normalize(OffsetDateTime dateTime) {
        return dateTime == null ? null : dateTime.withOffsetSameInstant(SAST);
    }
}
