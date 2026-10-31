package co.za.diwakae.event;

import co.za.diwakae.city.CityService;
import co.za.diwakae.event.dto.EventDateRangeResponse;
import co.za.diwakae.event.dto.EventFiltersResponse;
import co.za.diwakae.event.dto.EventResponse;
import co.za.diwakae.genre.GenreService;
import org.springframework.data.domain.Page;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Objects;
import java.util.Optional;

/**
 * The public read side of the event feature: the filtered feed, one venue page's events and the
 * filter payload. Query assembly and pagination live here; mapping lives in
 * {@link EventResponseMapper}.
 */
@Service
public class EventFeedService {

    private static final ZoneOffset SAST = ZoneOffset.ofHours(2);

    private final EventRepository eventRepository;
    private final GenreService genreService;
    private final CityService cityService;
    private final EventResponseMapper responseMapper;

    public EventFeedService(EventRepository eventRepository,
                            GenreService genreService,
                            CityService cityService,
                            EventResponseMapper responseMapper) {
        this.eventRepository = Objects.requireNonNull(eventRepository, "eventRepository");
        this.genreService = Objects.requireNonNull(genreService, "genreService");
        this.cityService = Objects.requireNonNull(cityService, "cityService");
        this.responseMapper = Objects.requireNonNull(responseMapper, "responseMapper");
    }

    @Transactional(readOnly = true)
    public Page<EventResponse> getEvents(int page, int size, EventFilter filter) {
        EventPageRequest pageRequest = new EventPageRequest(page, size);
        Page<Event> events = eventRepository.findAll(
                Specification.where(Objects.requireNonNull(filter, "filter").toSpecification()),
                pageRequest.toPageable());
        return responseMapper.toPage(events);
    }

    /** A venue page's public events, past and future, ordered by event date. */
    @Transactional(readOnly = true)
    public Page<EventResponse> getEventsForVenueProfile(Long venueProfileId, int page, int size) {
        EventPageRequest pageRequest = new EventPageRequest(page, size);
        Page<Event> events = eventRepository.findByVenueProfileId(
                Objects.requireNonNull(venueProfileId, "venueProfileId"),
                pageRequest.toPageable());
        return responseMapper.toPage(events);
    }

    @Transactional(readOnly = true)
    public EventFiltersResponse getFilters() {
        return new EventFiltersResponse(
                genreService.getGenres(),
                cityService.getCities(),
                dateRange().orElse(null));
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

    private static OffsetDateTime toSast(OffsetDateTime dateTime) {
        return dateTime.withOffsetSameInstant(SAST);
    }
}
