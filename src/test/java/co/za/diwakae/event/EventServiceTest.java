package co.za.diwakae.event;

import co.za.diwakae.city.City;
import co.za.diwakae.city.CityRepository;
import co.za.diwakae.city.CityService;
import co.za.diwakae.city.dto.CityResponse;
import co.za.diwakae.event.dto.EventDateRangeResponse;
import co.za.diwakae.event.dto.EventFiltersResponse;
import co.za.diwakae.event.dto.EventGenreResponse;
import co.za.diwakae.event.dto.EventRequest;
import co.za.diwakae.event.dto.EventResponse;
import co.za.diwakae.genre.Genre;
import co.za.diwakae.genre.GenreRepository;
import co.za.diwakae.genre.GenreService;
import co.za.diwakae.genre.dto.GenreResponse;
import co.za.diwakae.user.Role;
import co.za.diwakae.user.User;
import co.za.diwakae.user.UserRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class EventServiceTest {

    @Mock
    private EventRepository eventRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private CityRepository cityRepository;

    @Mock
    private GenreRepository genreRepository;

    @Mock
    private CityService cityService;

    @Mock
    private GenreService genreService;

    private EventService eventService;

    private static final String VENUE_EMAIL = "venue@example.com";
    private static final String VENUE_NAME = "The Venue";
    private static final long VENUE_ID = 1L;
    private static final long MISSING_VENUE_ID = 99L;

    @BeforeEach
    void setUp() {
        eventService = new EventService(
                eventRepository, userRepository, cityRepository, genreRepository, cityService, genreService);
    }

    private User venue() {
        return User.builder()
                .id(1L)
                .email(VENUE_EMAIL)
                .name(VENUE_NAME)
                .role(Role.VENUE)
                .build();
    }

    private City city() {
        return City.builder().id(7L).name("Cape Town").build();
    }

    private Genre genre(Long id, String name) {
        return Genre.builder().id(id).name(name).build();
    }

    /** Create-event tests request a future date because the service rejects past dates. */
    private static OffsetDateTime futureDate() {
        return OffsetDateTime.now().plusDays(30);
    }

    @Test
    void createEvent_resolvesCityNormalizesDateAndMapsResponse() {
        given(userRepository.findById(VENUE_ID)).willReturn(Optional.of(venue()));
        given(cityRepository.findById(7L)).willReturn(Optional.of(city()));
        given(genreRepository.findAllById(List.of(1L))).willReturn(List.of(genre(1L, "Amapiano")));
        given(eventRepository.save(any(Event.class))).willAnswer(invocation -> {
            Event event = invocation.getArgument(0);
            event.setId(42L);
            return event;
        });

        OffsetDateTime requestedDate = futureDate();

        EventResponse response = eventService.createEvent(
                new EventRequest("Live Jazz Night", "An evening of live jazz.",
                        requestedDate, 7L, List.of(1L)),
                VENUE_ID);

        assertThat(response.id()).isEqualTo(42L);
        assertThat(response.title()).isEqualTo("Live Jazz Night");
        assertThat(response.description()).isEqualTo("An evening of live jazz.");
        assertThat(response.eventDate()).isEqualTo(requestedDate.withOffsetSameInstant(ZoneOffset.ofHours(2)));
        assertThat(response.cityId()).isEqualTo(7L);
        assertThat(response.cityName()).isEqualTo("Cape Town");
        assertThat(response.venueId()).isEqualTo(1L);
        assertThat(response.venueEmail()).isEqualTo(VENUE_EMAIL);
        assertThat(response.venueName()).isEqualTo(VENUE_NAME);
        assertThat(response.genres()).extracting(EventGenreResponse::genreId).containsExactly(1L);
        assertThat(response.mainGenre()).isEqualTo(new EventGenreResponse(1L, "Amapiano", 1));

        ArgumentCaptor<Event> captor = ArgumentCaptor.forClass(Event.class);
        verify(eventRepository).save(captor.capture());
        assertThat(captor.getValue().getCity().getId()).isEqualTo(7L);
        assertThat(captor.getValue().getVenue().getId()).isEqualTo(1L);
    }

    @Test
    void createEvent_throws400WhenGenreIdsIsNull() {
        given(userRepository.findById(VENUE_ID)).willReturn(Optional.of(venue()));
        given(cityRepository.findById(7L)).willReturn(Optional.of(city()));

        assertThatThrownBy(() -> eventService.createEvent(
                new EventRequest("Live Jazz Night", null, futureDate(), 7L, null),
                VENUE_ID))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("must have at least one genre")
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode())
                        .isEqualTo(HttpStatus.BAD_REQUEST));

        verify(eventRepository, never()).save(any(Event.class));
    }

    @Test
    void createEvent_throws400WhenGenreIdsIsEmpty() {
        given(userRepository.findById(VENUE_ID)).willReturn(Optional.of(venue()));
        given(cityRepository.findById(7L)).willReturn(Optional.of(city()));

        assertThatThrownBy(() -> eventService.createEvent(
                new EventRequest("Live Jazz Night", null, futureDate(), 7L, List.of()),
                VENUE_ID))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("must have at least one genre")
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode())
                        .isEqualTo(HttpStatus.BAD_REQUEST));

        verify(eventRepository, never()).save(any(Event.class));
    }

    @Test
    void createEvent_withGenres_persistsRequestOrderAsPositionsAndMarksPositionOneAsMain() {
        given(userRepository.findById(VENUE_ID)).willReturn(Optional.of(venue()));
        given(cityRepository.findById(7L)).willReturn(Optional.of(city()));
        // findAllById deliberately returns the genres out of request order.
        given(genreRepository.findAllById(List.of(1L, 2L)))
                .willReturn(List.of(genre(2L, "House"), genre(1L, "Amapiano")));
        given(eventRepository.save(any(Event.class))).willAnswer(invocation -> {
            Event event = invocation.getArgument(0);
            event.setId(42L);
            return event;
        });

        EventResponse response = eventService.createEvent(
                new EventRequest("Live Jazz Night", null,
                        futureDate(), 7L, List.of(1L, 2L)),
                VENUE_ID);

        assertThat(response.genres()).extracting(EventGenreResponse::genreId).containsExactly(1L, 2L);
        assertThat(response.genres()).extracting(EventGenreResponse::genreName).containsExactly("Amapiano", "House");
        assertThat(response.genres()).extracting(EventGenreResponse::position).containsExactly(1, 2);
        assertThat(response.mainGenre()).isEqualTo(new EventGenreResponse(1L, "Amapiano", 1));

        ArgumentCaptor<Event> captor = ArgumentCaptor.forClass(Event.class);
        verify(eventRepository).save(captor.capture());
        assertThat(captor.getValue().getGenres())
                .extracting(EventGenre::getGenre)
                .extracting(Genre::getId)
                .containsExactly(1L, 2L);
        assertThat(captor.getValue().getGenres())
                .extracting(EventGenre::getPosition)
                .containsExactly(1, 2);
    }

    @Test
    void createEvent_throws400ForDuplicateGenreIds() {
        given(userRepository.findById(VENUE_ID)).willReturn(Optional.of(venue()));
        given(cityRepository.findById(7L)).willReturn(Optional.of(city()));

        assertThatThrownBy(() -> eventService.createEvent(
                new EventRequest("Live Jazz Night", null, futureDate(), 7L, List.of(1L, 1L)),
                VENUE_ID))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Duplicate genre ids")
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode())
                        .isEqualTo(HttpStatus.BAD_REQUEST));

        verify(eventRepository, never()).save(any(Event.class));
    }

    @Test
    void createEvent_throws400ForUnknownGenreId() {
        given(userRepository.findById(VENUE_ID)).willReturn(Optional.of(venue()));
        given(cityRepository.findById(7L)).willReturn(Optional.of(city()));
        given(genreRepository.findAllById(List.of(1L, 99L))).willReturn(List.of(genre(1L, "Amapiano")));

        assertThatThrownBy(() -> eventService.createEvent(
                new EventRequest("Live Jazz Night", null, futureDate(), 7L, List.of(1L, 99L)),
                VENUE_ID))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("Unknown genre id: 99")
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode())
                        .isEqualTo(HttpStatus.BAD_REQUEST));

        verify(eventRepository, never()).save(any(Event.class));
    }

    @Test
    void createEvent_throws400ForMoreThanThreeGenreIds() {
        given(userRepository.findById(VENUE_ID)).willReturn(Optional.of(venue()));
        given(cityRepository.findById(7L)).willReturn(Optional.of(city()));

        assertThatThrownBy(() -> eventService.createEvent(
                new EventRequest("Live Jazz Night", null, futureDate(), 7L, List.of(1L, 2L, 3L, 4L)),
                VENUE_ID))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("at most 3 genres")
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode())
                        .isEqualTo(HttpStatus.BAD_REQUEST));

        verify(eventRepository, never()).save(any(Event.class));
    }

    @Test
    void createEvent_throws401WhenAuthenticatedVenueNotFound() {
        given(userRepository.findById(MISSING_VENUE_ID)).willReturn(Optional.empty());

        assertThatThrownBy(() -> eventService.createEvent(
                new EventRequest("Live Jazz Night", null, futureDate(), 7L, null), MISSING_VENUE_ID))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode())
                        .isEqualTo(HttpStatus.UNAUTHORIZED));

        verify(cityRepository, never()).findById(any());
        verify(eventRepository, never()).save(any(Event.class));
    }

    @Test
    void createEvent_throws400WhenCityDoesNotExist() {
        given(userRepository.findById(VENUE_ID)).willReturn(Optional.of(venue()));
        given(cityRepository.findById(7L)).willReturn(Optional.empty());

        assertThatThrownBy(() -> eventService.createEvent(
                new EventRequest("Live Jazz Night", null, futureDate(), 7L, null), VENUE_ID))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode())
                        .isEqualTo(HttpStatus.BAD_REQUEST));

        verify(eventRepository, never()).save(any(Event.class));
    }

    @Test
    void createEvent_throws400WhenEventDateIsInThePast() {
        given(userRepository.findById(VENUE_ID)).willReturn(Optional.of(venue()));

        OffsetDateTime pastDate = OffsetDateTime.now().minusDays(1);

        assertThatThrownBy(() -> eventService.createEvent(
                new EventRequest("Live Jazz Night", null, pastDate, 7L, List.of(1L)),
                VENUE_ID))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("eventDate must be in the future")
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode())
                        .isEqualTo(HttpStatus.BAD_REQUEST));

        verify(cityRepository, never()).findById(any());
        verify(genreRepository, never()).findAllById(any());
        verify(eventRepository, never()).save(any(Event.class));
    }

    @Test
    void createEvent_throws400WhenEventDateIsJustBeforeNow() {
        given(userRepository.findById(VENUE_ID)).willReturn(Optional.of(venue()));

        OffsetDateTime justPast = OffsetDateTime.now().minusNanos(1);

        assertThatThrownBy(() -> eventService.createEvent(
                new EventRequest("Live Jazz Night", null, justPast, 7L, List.of(1L)),
                VENUE_ID))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("eventDate must be in the future")
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode())
                        .isEqualTo(HttpStatus.BAD_REQUEST));

        verify(eventRepository, never()).save(any(Event.class));
    }

    @Test
    void createEvent_acceptsFutureEventDateWithNonSastClientOffset() {
        given(userRepository.findById(VENUE_ID)).willReturn(Optional.of(venue()));
        given(cityRepository.findById(7L)).willReturn(Optional.of(city()));
        given(genreRepository.findAllById(List.of(1L))).willReturn(List.of(genre(1L, "Amapiano")));
        given(eventRepository.save(any(Event.class))).willAnswer(invocation -> {
            Event event = invocation.getArgument(0);
            event.setId(42L);
            return event;
        });

        // Future instant expressed in a negative offset, so the raw local time appears to be in the
        // past; the service must compare instants and ignore the client's offset.
        OffsetDateTime clientDate = OffsetDateTime.now(ZoneOffset.ofHours(-8)).plusMinutes(10);

        EventResponse response = eventService.createEvent(
                new EventRequest("Live Jazz Night", null, clientDate, 7L, List.of(1L)), VENUE_ID);

        assertThat(response.eventDate()).isEqualTo(clientDate.withOffsetSameInstant(ZoneOffset.ofHours(2)));
        assertThat(response.eventDate().getOffset()).isEqualTo(ZoneOffset.ofHours(2));

        ArgumentCaptor<Event> captor = ArgumentCaptor.forClass(Event.class);
        verify(eventRepository).save(captor.capture());
        assertThat(captor.getValue().getEventDate())
                .isEqualTo(clientDate.withOffsetSameInstant(ZoneOffset.ofHours(2)));
    }

    @Test
    void getEvents_appliesSpecificationAndSortsByEventDateAscending() {
        Event event = Event.builder()
                .id(42L)
                .venue(venue())
                .city(city())
                .title("Live Jazz Night")
                .eventDate(OffsetDateTime.parse("2026-10-01T19:00:00+02:00"))
                .build();
        Page<Event> page = new PageImpl<>(List.of(event), PageRequest.of(0, 10), 1);
        given(eventRepository.findAll(any(Specification.class), any(Pageable.class))).willReturn(page);

        Page<EventResponse> response = eventService.getEvents(0, 10, EventFilter.empty());

        assertThat(response.getTotalElements()).isEqualTo(1);
        EventResponse mapped = response.getContent().get(0);
        assertThat(mapped.id()).isEqualTo(42L);
        assertThat(mapped.title()).isEqualTo("Live Jazz Night");
        assertThat(mapped.cityId()).isEqualTo(7L);
        assertThat(mapped.cityName()).isEqualTo("Cape Town");
        assertThat(mapped.venueEmail()).isEqualTo(VENUE_EMAIL);
        assertThat(mapped.venueName()).isEqualTo(VENUE_NAME);

        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
        verify(eventRepository).findAll(any(Specification.class), pageableCaptor.capture());
        assertThat(pageableCaptor.getValue().getSort().getOrderFor("eventDate").getDirection())
                .isEqualTo(Sort.Direction.ASC);
    }

    @Test
    void getEvents_withCityAndGenreFilter_usesSpecificationAndKeepsTotalsFromFilter() {
        Event event = Event.builder()
                .id(42L)
                .venue(venue())
                .city(city())
                .title("Live Jazz Night")
                .eventDate(OffsetDateTime.parse("2026-10-01T19:00:00+02:00"))
                .build();
        Page<Event> page = new PageImpl<>(List.of(event), PageRequest.of(0, 1), 5);
        given(eventRepository.findAll(any(Specification.class), any(Pageable.class))).willReturn(page);

        Page<EventResponse> response = eventService.getEvents(0, 1, new EventFilter(7L, 3L, false));

        assertThat(response.getTotalElements()).isEqualTo(5);
        assertThat(response.getTotalPages()).isEqualTo(5);
        assertThat(response.getContent()).hasSize(1);
        assertThat(response.getContent().get(0).cityId()).isEqualTo(7L);

        ArgumentCaptor<Specification<Event>> specificationCaptor = ArgumentCaptor.forClass(Specification.class);
        verify(eventRepository).findAll(specificationCaptor.capture(), any(Pageable.class));
        assertThat(specificationCaptor.getValue()).isNotNull();
    }

    @Test
    void getEvents_clampsSizeToMaximumPageSize() {
        given(eventRepository.findAll(any(Specification.class), any(Pageable.class)))
                .willReturn(new PageImpl<>(List.of()));

        eventService.getEvents(0, 1000, EventFilter.empty());

        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
        verify(eventRepository).findAll(any(Specification.class), pageableCaptor.capture());
        assertThat(pageableCaptor.getValue().getPageNumber()).isZero();
        assertThat(pageableCaptor.getValue().getPageSize()).isEqualTo(50);
    }

    @Test
    void getEvents_clampsNegativePageAndSizeToTheirMinimums() {
        given(eventRepository.findAll(any(Specification.class), any(Pageable.class)))
                .willReturn(new PageImpl<>(List.of()));

        eventService.getEvents(-5, -10, EventFilter.empty());

        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
        verify(eventRepository).findAll(any(Specification.class), pageableCaptor.capture());
        assertThat(pageableCaptor.getValue().getPageNumber()).isZero();
        assertThat(pageableCaptor.getValue().getPageSize()).isEqualTo(1);
    }

    @Test
    void getFilters_returnsGenresCitiesAndDateRangeNormalizedToSast() {
        given(genreService.getGenres()).willReturn(List.of(new GenreResponse(1L, "Amapiano")));
        given(cityService.getCities()).willReturn(List.of(new CityResponse(7L, "Cape Town")));
        given(eventRepository.findMinEventDate()).willReturn(OffsetDateTime.parse("2026-10-01T17:00:00Z"));
        given(eventRepository.findMaxEventDate()).willReturn(OffsetDateTime.parse("2026-10-30T17:00:00Z"));

        EventFiltersResponse filters = eventService.getFilters();

        assertThat(filters.genres()).containsExactly(new GenreResponse(1L, "Amapiano"));
        assertThat(filters.cities()).containsExactly(new CityResponse(7L, "Cape Town"));
        assertThat(filters.dateRange()).isEqualTo(new EventDateRangeResponse(
                OffsetDateTime.parse("2026-10-01T19:00:00+02:00"),
                OffsetDateTime.parse("2026-10-30T19:00:00+02:00")));
    }

    @Test
    void getFilters_returnsNullDateRangeWhenThereAreNoEvents() {
        given(genreService.getGenres()).willReturn(List.of());
        given(cityService.getCities()).willReturn(List.of());
        given(eventRepository.findMinEventDate()).willReturn(null);
        given(eventRepository.findMaxEventDate()).willReturn(null);

        EventFiltersResponse filters = eventService.getFilters();

        assertThat(filters.genres()).isEmpty();
        assertThat(filters.cities()).isEmpty();
        assertThat(filters.dateRange()).isNull();
    }
}