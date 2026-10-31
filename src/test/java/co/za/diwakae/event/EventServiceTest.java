package co.za.diwakae.event;

import co.za.diwakae.city.City;
import co.za.diwakae.city.CityRepository;
import co.za.diwakae.city.CityService;
import co.za.diwakae.city.dto.CityResponse;
import co.za.diwakae.common.exception.InvalidRequestException;
import co.za.diwakae.event.dto.EventDateRangeResponse;
import co.za.diwakae.event.dto.EventFiltersResponse;
import co.za.diwakae.event.dto.EventGenreResponse;
import co.za.diwakae.event.dto.EventImageResponse;
import co.za.diwakae.event.dto.EventPatchRequest;
import co.za.diwakae.event.dto.EventRequest;
import co.za.diwakae.event.dto.EventResponse;
import co.za.diwakae.event.image.ImageNamespace;
import co.za.diwakae.event.image.ImageProcessor;
import co.za.diwakae.event.image.ImageStorage;
import co.za.diwakae.event.image.MediaStorageException;
import co.za.diwakae.event.image.MediaUrlBuilder;
import co.za.diwakae.event.image.ProcessedImage;
import co.za.diwakae.event.image.ProcessedVariant;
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
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.lenient;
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

    @Mock
    private EventImageRepository eventImageRepository;

    @Mock
    private ImageProcessor imageProcessor;

    @Mock
    private ImageStorage imageStorage;

    @Mock
    private MediaUrlBuilder mediaUrlBuilder;

    @Mock
    private VenueSummaryProvider venueSummaryProvider;

    private EventService eventService;

    private static final String VENUE_EMAIL = "venue@example.com";
    private static final String VENUE_NAME = "The Venue";
    private static final long VENUE_ID = 1L;
    private static final long VENUE_PROFILE_ID = 500L;
    private static final long OTHER_ACCOUNT_ID = 99L;
    private static final long EVENT_ID = 42L;
    private static final long CITY_ID = 7L;

    @BeforeEach
    void setUp() {
        eventService = new EventService(
                eventRepository, eventImageRepository, userRepository, cityRepository, genreRepository,
                cityService, genreService, imageProcessor, imageStorage, mediaUrlBuilder,
                new NoOpTransactionManager(), Optional.of(venueSummaryProvider));

        // Most tests exercise a caller that owns the venue page; denial tests override this.
        lenient().when(venueSummaryProvider.isOwnedBy(anyLong(), anyLong())).thenReturn(true);
    }

    /** Runs TransactionTemplate callbacks immediately; commit/rollback are no-ops for unit tests. */
    private static final class NoOpTransactionManager implements PlatformTransactionManager {

        @Override
        public TransactionStatus getTransaction(TransactionDefinition definition) {
            return new SimpleTransactionStatus();
        }

        @Override
        public void commit(TransactionStatus status) {
        }

        @Override
        public void rollback(TransactionStatus status) {
        }
    }

    private User venue() {
        return User.builder()
                .id(VENUE_ID)
                .email(VENUE_EMAIL)
                .name(VENUE_NAME)
                .role(Role.VENUE)
                .build();
    }

    private City city() {
        return City.builder().id(CITY_ID).name("Cape Town").build();
    }

    private Genre genre(Long id, String name) {
        return Genre.builder().id(id).name(name).build();
    }

    /** Create-event tests request a future date because the service rejects past dates. */
    private static OffsetDateTime futureDate() {
        return OffsetDateTime.now().plusDays(30);
    }

    private Event event() {
        return Event.builder()
                .id(EVENT_ID)
                .venueProfileId(VENUE_PROFILE_ID)
                .city(city())
                .title("Live Jazz Night")
                .eventDate(OffsetDateTime.parse("2026-10-01T19:00:00+02:00"))
                .build();
    }

    /** Every mappable event carries at least one genre: mainGenre is non-null by contract. */
    private Event withGenre(Event event) {
        event.getGenres().add(EventGenre.builder()
                .event(event)
                .genre(genre(1L, "Amapiano"))
                .position(1)
                .build());
        return event;
    }

    // ---------------------------------------------------------------- create

    @Test
    void createEvent_resolvesCityNormalizesDateAndMapsResponse() {
        given(userRepository.findById(VENUE_ID)).willReturn(Optional.of(venue()));
        given(cityRepository.findById(CITY_ID)).willReturn(Optional.of(city()));
        given(genreRepository.findAllById(List.of(1L))).willReturn(List.of(genre(1L, "Amapiano")));
        given(venueSummaryProvider.summariesFor(Set.of(VENUE_PROFILE_ID)))
                .willReturn(Map.of(VENUE_PROFILE_ID, new VenueSummary(VENUE_NAME, null)));
        given(eventRepository.save(any(Event.class))).willAnswer(invocation -> {
            Event event = invocation.getArgument(0);
            event.setId(EVENT_ID);
            return event;
        });

        OffsetDateTime requestedDate = futureDate();

        EventResponse response = eventService.createEvent(
                new EventRequest("Live Jazz Night", "An evening of live jazz.",
                        requestedDate, CITY_ID, VENUE_PROFILE_ID, List.of(1L)),
                VENUE_ID);

        assertThat(response.id()).isEqualTo(EVENT_ID);
        assertThat(response.title()).isEqualTo("Live Jazz Night");
        assertThat(response.description()).isEqualTo("An evening of live jazz.");
        assertThat(response.eventDate()).isEqualTo(requestedDate.withOffsetSameInstant(ZoneOffset.ofHours(2)));
        assertThat(response.cityId()).isEqualTo(CITY_ID);
        assertThat(response.cityName()).isEqualTo("Cape Town");
        assertThat(response.venueId()).isEqualTo(VENUE_PROFILE_ID);
        assertThat(response.venueName()).isEqualTo(VENUE_NAME);
        assertThat(response.venueImageUrl()).isNull();
        assertThat(response.genres()).extracting(EventGenreResponse::genreId).containsExactly(1L);
        assertThat(response.mainGenre()).isEqualTo(new EventGenreResponse(1L, "Amapiano", 1));

        ArgumentCaptor<Event> captor = ArgumentCaptor.forClass(Event.class);
        verify(eventRepository).save(captor.capture());
        assertThat(captor.getValue().getCity().getId()).isEqualTo(CITY_ID);
        assertThat(captor.getValue().getVenueProfileId()).isEqualTo(VENUE_PROFILE_ID);
    }

    @Test
    void createEvent_throws404WhenTheCallerDoesNotOwnTheVenuePage() {
        given(userRepository.findById(VENUE_ID)).willReturn(Optional.of(venue()));
        given(venueSummaryProvider.isOwnedBy(VENUE_PROFILE_ID, VENUE_ID)).willReturn(false);

        assertThatThrownBy(() -> eventService.createEvent(
                new EventRequest("Live Jazz Night", null, futureDate(), CITY_ID, VENUE_PROFILE_ID, List.of(1L)),
                VENUE_ID))
                .isInstanceOf(VenueNotOwnedException.class)
                .hasMessage("Venue not found");

        verify(cityRepository, never()).findById(any());
        verify(eventRepository, never()).save(any(Event.class));
    }

    @Test
    void createEvent_throws404WhenTheVenuePageIsMissing() {
        given(userRepository.findById(VENUE_ID)).willReturn(Optional.of(venue()));

        assertThatThrownBy(() -> eventService.createEvent(
                new EventRequest("Live Jazz Night", null, futureDate(), CITY_ID, null, List.of(1L)),
                VENUE_ID))
                .isInstanceOf(VenueNotOwnedException.class);

        verify(eventRepository, never()).save(any(Event.class));
    }

    @Test
    void createEvent_throws400WhenGenreIdsIsNull() {
        given(userRepository.findById(VENUE_ID)).willReturn(Optional.of(venue()));
        given(cityRepository.findById(CITY_ID)).willReturn(Optional.of(city()));

        assertThatThrownBy(() -> eventService.createEvent(
                new EventRequest("Live Jazz Night", null, futureDate(), CITY_ID, VENUE_PROFILE_ID, null),
                VENUE_ID))
                .isInstanceOf(InvalidEventException.class)
                .hasMessageContaining("must have at least one genre");

        verify(eventRepository, never()).save(any(Event.class));
    }

    @Test
    void createEvent_throws400WhenGenreIdsIsEmpty() {
        given(userRepository.findById(VENUE_ID)).willReturn(Optional.of(venue()));
        given(cityRepository.findById(CITY_ID)).willReturn(Optional.of(city()));

        assertThatThrownBy(() -> eventService.createEvent(
                new EventRequest("Live Jazz Night", null, futureDate(), CITY_ID, VENUE_PROFILE_ID, List.of()),
                VENUE_ID))
                .isInstanceOf(InvalidEventException.class)
                .hasMessageContaining("must have at least one genre");

        verify(eventRepository, never()).save(any(Event.class));
    }

    @Test
    void createEvent_withGenres_persistsRequestOrderAsPositionsAndMarksPositionOneAsMain() {
        given(userRepository.findById(VENUE_ID)).willReturn(Optional.of(venue()));
        given(cityRepository.findById(CITY_ID)).willReturn(Optional.of(city()));
        // findAllById deliberately returns the genres out of request order.
        given(genreRepository.findAllById(List.of(1L, 2L)))
                .willReturn(List.of(genre(2L, "House"), genre(1L, "Amapiano")));
        given(eventRepository.save(any(Event.class))).willAnswer(invocation -> {
            Event event = invocation.getArgument(0);
            event.setId(EVENT_ID);
            return event;
        });

        EventResponse response = eventService.createEvent(
                new EventRequest("Live Jazz Night", null, futureDate(), CITY_ID, VENUE_PROFILE_ID, List.of(1L, 2L)),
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
        given(cityRepository.findById(CITY_ID)).willReturn(Optional.of(city()));

        assertThatThrownBy(() -> eventService.createEvent(
                new EventRequest("Live Jazz Night", null, futureDate(), CITY_ID, VENUE_PROFILE_ID, List.of(1L, 1L)),
                VENUE_ID))
                .isInstanceOf(InvalidEventException.class)
                .hasMessageContaining("Duplicate genre ids");

        verify(eventRepository, never()).save(any(Event.class));
    }

    @Test
    void createEvent_throws400ForUnknownGenreId() {
        given(userRepository.findById(VENUE_ID)).willReturn(Optional.of(venue()));
        given(cityRepository.findById(CITY_ID)).willReturn(Optional.of(city()));
        given(genreRepository.findAllById(List.of(1L, 99L))).willReturn(List.of(genre(1L, "Amapiano")));

        assertThatThrownBy(() -> eventService.createEvent(
                new EventRequest("Live Jazz Night", null, futureDate(), CITY_ID, VENUE_PROFILE_ID, List.of(1L, 99L)),
                VENUE_ID))
                .isInstanceOf(InvalidEventException.class)
                .hasMessageContaining("Unknown genre id: 99");

        verify(eventRepository, never()).save(any(Event.class));
    }

    @Test
    void createEvent_throws400ForMoreThanThreeGenreIds() {
        given(userRepository.findById(VENUE_ID)).willReturn(Optional.of(venue()));
        given(cityRepository.findById(CITY_ID)).willReturn(Optional.of(city()));

        assertThatThrownBy(() -> eventService.createEvent(
                new EventRequest("Live Jazz Night", null, futureDate(), CITY_ID, VENUE_PROFILE_ID, List.of(1L, 2L, 3L, 4L)),
                VENUE_ID))
                .isInstanceOf(InvalidEventException.class)
                .hasMessageContaining("at most 3 genres");

        verify(eventRepository, never()).save(any(Event.class));
    }

    @Test
    void createEvent_throws401WhenAuthenticatedVenueNotFound() {
        given(userRepository.findById(OTHER_ACCOUNT_ID)).willReturn(Optional.empty());

        assertThatThrownBy(() -> eventService.createEvent(
                new EventRequest("Live Jazz Night", null, futureDate(), CITY_ID, VENUE_PROFILE_ID, null), OTHER_ACCOUNT_ID))
                .isInstanceOf(VenueAccountMissingException.class);

        verify(cityRepository, never()).findById(any());
        verify(eventRepository, never()).save(any(Event.class));
    }

    @Test
    void createEvent_throws400WhenCityDoesNotExist() {
        given(userRepository.findById(VENUE_ID)).willReturn(Optional.of(venue()));
        given(cityRepository.findById(CITY_ID)).willReturn(Optional.empty());

        assertThatThrownBy(() -> eventService.createEvent(
                new EventRequest("Live Jazz Night", null, futureDate(), CITY_ID, VENUE_PROFILE_ID, null), VENUE_ID))
                .isInstanceOf(InvalidEventException.class)
                .hasMessageContaining("Unknown city id");

        verify(eventRepository, never()).save(any(Event.class));
    }

    @Test
    void createEvent_throws400WhenEventDateIsInThePast() {
        given(userRepository.findById(VENUE_ID)).willReturn(Optional.of(venue()));

        OffsetDateTime pastDate = OffsetDateTime.now().minusDays(1);

        assertThatThrownBy(() -> eventService.createEvent(
                new EventRequest("Live Jazz Night", null, pastDate, CITY_ID, VENUE_PROFILE_ID, List.of(1L)),
                VENUE_ID))
                .isInstanceOf(InvalidEventException.class)
                .hasMessageContaining("eventDate must be in the future");

        verify(cityRepository, never()).findById(any());
        verify(genreRepository, never()).findAllById(any());
        verify(eventRepository, never()).save(any(Event.class));
    }

    @Test
    void createEvent_throws400WhenEventDateIsJustBeforeNow() {
        given(userRepository.findById(VENUE_ID)).willReturn(Optional.of(venue()));

        OffsetDateTime justPast = OffsetDateTime.now().minusNanos(1);

        assertThatThrownBy(() -> eventService.createEvent(
                new EventRequest("Live Jazz Night", null, justPast, CITY_ID, VENUE_PROFILE_ID, List.of(1L)),
                VENUE_ID))
                .isInstanceOf(InvalidEventException.class)
                .hasMessageContaining("eventDate must be in the future");

        verify(eventRepository, never()).save(any(Event.class));
    }

    @Test
    void createEvent_acceptsFutureEventDateWithNonSastClientOffset() {
        given(userRepository.findById(VENUE_ID)).willReturn(Optional.of(venue()));
        given(cityRepository.findById(CITY_ID)).willReturn(Optional.of(city()));
        given(genreRepository.findAllById(List.of(1L))).willReturn(List.of(genre(1L, "Amapiano")));
        given(eventRepository.save(any(Event.class))).willAnswer(invocation -> {
            Event event = invocation.getArgument(0);
            event.setId(EVENT_ID);
            return event;
        });

        // Future instant expressed in a negative offset, so the raw local time appears to be in the
        // past; the service must compare instants and ignore the client's offset.
        OffsetDateTime clientDate = OffsetDateTime.now(ZoneOffset.ofHours(-8)).plusMinutes(10);

        EventResponse response = eventService.createEvent(
                new EventRequest("Live Jazz Night", null, clientDate, CITY_ID, VENUE_PROFILE_ID, List.of(1L)), VENUE_ID);

        assertThat(response.eventDate()).isEqualTo(clientDate.withOffsetSameInstant(ZoneOffset.ofHours(2)));
        assertThat(response.eventDate().getOffset()).isEqualTo(ZoneOffset.ofHours(2));

        ArgumentCaptor<Event> captor = ArgumentCaptor.forClass(Event.class);
        verify(eventRepository).save(captor.capture());
        assertThat(captor.getValue().getEventDate())
                .isEqualTo(clientDate.withOffsetSameInstant(ZoneOffset.ofHours(2)));
    }

    // ------------------------------------------------------------- feed

    @Test
    void getEvents_appliesSpecificationAndSortsByEventDateAscending() {
        Page<Event> page = new PageImpl<>(List.of(withGenre(event())), PageRequest.of(0, 10), 1);
        given(eventRepository.findAll(any(Specification.class), any(Pageable.class))).willReturn(page);
        given(venueSummaryProvider.summariesFor(Set.of(VENUE_PROFILE_ID)))
                .willReturn(Map.of(VENUE_PROFILE_ID, new VenueSummary(VENUE_NAME, null)));

        Page<EventResponse> response = eventService.getEvents(0, 10, EventFilter.empty());

        assertThat(response.getTotalElements()).isEqualTo(1);
        EventResponse mapped = response.getContent().get(0);
        assertThat(mapped.id()).isEqualTo(EVENT_ID);
        assertThat(mapped.title()).isEqualTo("Live Jazz Night");
        assertThat(mapped.cityId()).isEqualTo(CITY_ID);
        assertThat(mapped.cityName()).isEqualTo("Cape Town");
        assertThat(mapped.venueId()).isEqualTo(VENUE_PROFILE_ID);
        assertThat(mapped.venueName()).isEqualTo(VENUE_NAME);

        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
        verify(eventRepository).findAll(any(Specification.class), pageableCaptor.capture());
        assertThat(pageableCaptor.getValue().getSort().getOrderFor("eventDate").getDirection())
                .isEqualTo(Sort.Direction.ASC);
    }

    @Test
    void getEvents_withCityAndGenreFilter_usesSpecificationAndKeepsTotalsFromFilter() {
        Page<Event> page = new PageImpl<>(List.of(withGenre(event())), PageRequest.of(0, 1), 5);
        given(eventRepository.findAll(any(Specification.class), any(Pageable.class))).willReturn(page);

        Page<EventResponse> response = eventService.getEvents(0, 1, new EventFilter(CITY_ID, 3L, false));

        assertThat(response.getTotalElements()).isEqualTo(5);
        assertThat(response.getTotalPages()).isEqualTo(5);
        assertThat(response.getContent()).hasSize(1);
        assertThat(response.getContent().get(0).cityId()).isEqualTo(CITY_ID);

        ArgumentCaptor<Specification<Event>> specificationCaptor = ArgumentCaptor.forClass(Specification.class);
        verify(eventRepository).findAll(specificationCaptor.capture(), any(Pageable.class));
        assertThat(specificationCaptor.getValue()).isNotNull();
    }

    @Test
    void getEvents_throws400WhenPageIsNegative() {
        assertThatThrownBy(() -> eventService.getEvents(-1, 10, EventFilter.empty()))
                .isInstanceOf(InvalidPaginationException.class)
                .hasMessageContaining("page must be 0 or greater");

        verify(eventRepository, never()).findAll(any(Specification.class), any(Pageable.class));
    }

    @Test
    void getEvents_throws400WhenSizeIsBelowOne() {
        assertThatThrownBy(() -> eventService.getEvents(0, 0, EventFilter.empty()))
                .isInstanceOf(InvalidPaginationException.class)
                .hasMessageContaining("size must be between 1 and 100");

        verify(eventRepository, never()).findAll(any(Specification.class), any(Pageable.class));
    }

    @Test
    void getEvents_throws400WhenSizeExceedsOneHundred() {
        assertThatThrownBy(() -> eventService.getEvents(0, 101, EventFilter.empty()))
                .isInstanceOf(InvalidPaginationException.class)
                .hasMessageContaining("size must be between 1 and 100");

        verify(eventRepository, never()).findAll(any(Specification.class), any(Pageable.class));
    }

    @Test
    void getEvents_mapsImagesWithOrderedVariantsAndRelativeUrls() {
        Event event = withGenre(event());
        event.getImages().add(EventImage.builder()
                .id(8L)
                .event(event)
                .objectKey("events/42/key")
                .position((short) 1)
                .width(2000)
                .height(1000)
                .createdAt(Instant.now())
                .build());
        given(eventRepository.findAll(any(Specification.class), any(Pageable.class)))
                .willReturn(new PageImpl<>(List.of(event), PageRequest.of(0, 10), 1));
        given(mediaUrlBuilder.url("events/42/key", 480)).willReturn("/media/events/42/key-480.jpg");
        given(mediaUrlBuilder.url("events/42/key", 960)).willReturn("/media/events/42/key-960.jpg");
        given(mediaUrlBuilder.url("events/42/key", 1600)).willReturn("/media/events/42/key-1600.jpg");

        EventImageResponse image = eventService.getEvents(0, 10, EventFilter.empty())
                .getContent().get(0).images().get(0);

        assertThat(image.id()).isEqualTo(8L);
        assertThat(image.position()).isEqualTo(1);
        assertThat(image.width()).isEqualTo(2000);
        assertThat(image.height()).isEqualTo(1000);
        assertThat(image.variants()).extracting(variant -> variant.size())
                .containsExactly("card", "medium", "large");
        assertThat(image.variants()).extracting(variant -> variant.width())
                .containsExactly(480, 960, 1600);
        assertThat(image.variants()).extracting(variant -> variant.height())
                .containsExactly(240, 480, 800);
        assertThat(image.variants().get(0).url()).isEqualTo("/media/events/42/key-480.jpg");
    }

    // ------------------------------------------------------- venue page events

    @Test
    void getEventsForVenueProfile_mapsTheVenuePageSortedByEventDate() {
        given(eventRepository.findByVenueProfileId(any(Long.class), any(Pageable.class)))
                .willReturn(new PageImpl<>(List.of(withGenre(event())), PageRequest.of(1, 5), 6));

        Page<EventResponse> response = eventService.getEventsForVenueProfile(VENUE_PROFILE_ID, 1, 5);

        assertThat(response.getTotalElements()).isEqualTo(6);
        assertThat(response.getContent()).hasSize(1);
        assertThat(response.getContent().get(0).id()).isEqualTo(EVENT_ID);
        assertThat(response.getContent().get(0).venueId()).isEqualTo(VENUE_PROFILE_ID);

        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
        verify(eventRepository).findByVenueProfileId(any(Long.class), pageableCaptor.capture());
        assertThat(pageableCaptor.getValue().getPageNumber()).isEqualTo(1);
        assertThat(pageableCaptor.getValue().getPageSize()).isEqualTo(5);
        assertThat(pageableCaptor.getValue().getSort().getOrderFor("eventDate").getDirection())
                .isEqualTo(Sort.Direction.ASC);
    }

    @Test
    void getEventsForVenueProfile_throws400WhenSizeIsOutOfRange() {
        assertThatThrownBy(() -> eventService.getEventsForVenueProfile(VENUE_PROFILE_ID, 0, 101))
                .isInstanceOf(InvalidPaginationException.class);

        verify(eventRepository, never()).findByVenueProfileId(any(Long.class), any(Pageable.class));
    }

    // ------------------------------------------------------------- detail

    @Test
    void getEvent_returnsTheMappedEvent() {
        given(eventRepository.findWithCityById(EVENT_ID)).willReturn(Optional.of(withGenre(event())));

        EventResponse response = eventService.getEvent(EVENT_ID);

        assertThat(response.id()).isEqualTo(EVENT_ID);
        assertThat(response.title()).isEqualTo("Live Jazz Night");
        assertThat(response.eventDate()).isEqualTo(OffsetDateTime.parse("2026-10-01T19:00:00+02:00"));
        assertThat(response.venueId()).isEqualTo(VENUE_PROFILE_ID);
        assertThat(response.mainGenre()).isEqualTo(new EventGenreResponse(1L, "Amapiano", 1));
        assertThat(response.images()).isEmpty();
    }

    @Test
    void getEvent_throws404WhenTheEventDoesNotExist() {
        given(eventRepository.findWithCityById(EVENT_ID)).willReturn(Optional.empty());

        assertThatThrownBy(() -> eventService.getEvent(EVENT_ID))
                .isInstanceOf(EventNotFoundException.class);
    }

    @Test
    void getEvent_prefersTheVenueProfileNameAndImage() {
        given(eventRepository.findWithCityById(EVENT_ID)).willReturn(Optional.of(withGenre(event())));
        given(venueSummaryProvider.summariesFor(Set.of(VENUE_PROFILE_ID)))
                .willReturn(Map.of(VENUE_PROFILE_ID,
                        new VenueSummary("The Profile", "/media/venues/9/key-480.jpg")));

        EventResponse response = eventService.getEvent(EVENT_ID);

        assertThat(response.venueName()).isEqualTo("The Profile");
        assertThat(response.venueImageUrl()).isEqualTo("/media/venues/9/key-480.jpg");
    }

    @Test
    void getEvent_returnsNoVenueNameWhenNoProfileProviderIsRegistered() {
        eventService = new EventService(
                eventRepository, eventImageRepository, userRepository, cityRepository, genreRepository,
                cityService, genreService, imageProcessor, imageStorage, mediaUrlBuilder,
                new NoOpTransactionManager(), Optional.empty());
        given(eventRepository.findWithCityById(EVENT_ID)).willReturn(Optional.of(withGenre(event())));

        EventResponse response = eventService.getEvent(EVENT_ID);

        assertThat(response.venueId()).isEqualTo(VENUE_PROFILE_ID);
        assertThat(response.venueName()).isNull();
        assertThat(response.venueImageUrl()).isNull();
    }

    // ------------------------------------------------------------- update

    @Test
    void updateEvent_updatesOnlyTheProvidedFields() {
        Event event = withGenre(event());
        OffsetDateTime originalDate = event.getEventDate();
        given(eventRepository.findWithCityById(EVENT_ID)).willReturn(Optional.of(event));

        EventResponse response = eventService.updateEvent(
                EVENT_ID, new EventPatchRequest("Renamed Night", null, null, null, null), VENUE_ID);

        assertThat(response.title()).isEqualTo("Renamed Night");
        assertThat(response.eventDate()).isEqualTo(originalDate.withOffsetSameInstant(ZoneOffset.ofHours(2)));
        assertThat(response.cityId()).isEqualTo(CITY_ID);
        assertThat(response.genres()).hasSize(1);
        verify(eventRepository, never()).saveAndFlush(any(Event.class));
        verify(cityRepository, never()).findById(any());
        verify(genreRepository, never()).findAllById(any());
    }

    @Test
    void updateEvent_normalizesTheNewDateToSast() {
        Event event = withGenre(event());
        given(eventRepository.findWithCityById(EVENT_ID)).willReturn(Optional.of(event));

        OffsetDateTime newDate = OffsetDateTime.now(ZoneOffset.UTC).plusDays(10);

        EventResponse response = eventService.updateEvent(
                EVENT_ID, new EventPatchRequest(null, null, newDate, null, null), VENUE_ID);

        assertThat(response.eventDate()).isEqualTo(newDate.withOffsetSameInstant(ZoneOffset.ofHours(2)));
        assertThat(event.getEventDate()).isEqualTo(newDate.withOffsetSameInstant(ZoneOffset.ofHours(2)));
    }

    @Test
    void updateEvent_replacesTheGenresInRequestOrder() {
        Event event = withGenre(event());
        given(eventRepository.findWithCityById(EVENT_ID)).willReturn(Optional.of(event));
        given(genreRepository.findAllById(List.of(3L, 2L)))
                .willReturn(List.of(genre(2L, "House"), genre(3L, "Kwaito")));

        EventResponse response = eventService.updateEvent(
                EVENT_ID, new EventPatchRequest(null, null, null, null, List.of(3L, 2L)), VENUE_ID);

        assertThat(response.genres()).extracting(EventGenreResponse::genreId).containsExactly(3L, 2L);
        assertThat(response.genres()).extracting(EventGenreResponse::position).containsExactly(1, 2);
        assertThat(response.mainGenre()).isEqualTo(new EventGenreResponse(3L, "Kwaito", 1));

        ArgumentCaptor<Event> captor = ArgumentCaptor.forClass(Event.class);
        verify(eventRepository).saveAndFlush(captor.capture());
        assertThat(captor.getValue().getGenres())
                .extracting(EventGenre::getGenre)
                .extracting(Genre::getId)
                .containsExactly(3L, 2L);
    }

    @Test
    void updateEvent_throws404WhenAnotherAccountOwnsTheEvent() {
        Event event = withGenre(event());
        given(eventRepository.findWithCityById(EVENT_ID)).willReturn(Optional.of(event));
        given(venueSummaryProvider.isOwnedBy(VENUE_PROFILE_ID, OTHER_ACCOUNT_ID)).willReturn(false);

        assertThatThrownBy(() -> eventService.updateEvent(
                EVENT_ID, new EventPatchRequest("Hijacked", null, null, null, null), OTHER_ACCOUNT_ID))
                .isInstanceOf(EventNotFoundException.class);

        assertThat(event.getTitle()).isEqualTo("Live Jazz Night");
    }

    @Test
    void updateEvent_throws404WhenTheEventDoesNotExist() {
        given(eventRepository.findWithCityById(EVENT_ID)).willReturn(Optional.empty());

        assertThatThrownBy(() -> eventService.updateEvent(
                EVENT_ID, new EventPatchRequest("Renamed", null, null, null, null), VENUE_ID))
                .isInstanceOf(EventNotFoundException.class);
    }

    @Test
    void updateEvent_throws400ForABlankTitle() {
        given(eventRepository.findWithCityById(EVENT_ID)).willReturn(Optional.of(withGenre(event())));

        assertThatThrownBy(() -> eventService.updateEvent(
                EVENT_ID, new EventPatchRequest("   ", null, null, null, null), VENUE_ID))
                .isInstanceOf(InvalidEventException.class)
                .hasMessageContaining("title");
    }

    @Test
    void updateEvent_throws400ForAPastDate() {
        given(eventRepository.findWithCityById(EVENT_ID)).willReturn(Optional.of(withGenre(event())));

        OffsetDateTime past = OffsetDateTime.now().minusDays(1);

        assertThatThrownBy(() -> eventService.updateEvent(
                EVENT_ID, new EventPatchRequest(null, null, past, null, null), VENUE_ID))
                .isInstanceOf(InvalidEventException.class)
                .hasMessageContaining("eventDate must be in the future");
    }

    @Test
    void updateEvent_throws400ForAnUnknownCity() {
        given(eventRepository.findWithCityById(EVENT_ID)).willReturn(Optional.of(withGenre(event())));
        given(cityRepository.findById(999L)).willReturn(Optional.empty());

        assertThatThrownBy(() -> eventService.updateEvent(
                EVENT_ID, new EventPatchRequest(null, null, null, 999L, null), VENUE_ID))
                .isInstanceOf(InvalidEventException.class)
                .hasMessageContaining("Unknown city id: 999");
    }

    @Test
    void updateEvent_throws400ForAnEmptyGenreList() {
        given(eventRepository.findWithCityById(EVENT_ID)).willReturn(Optional.of(withGenre(event())));

        assertThatThrownBy(() -> eventService.updateEvent(
                EVENT_ID, new EventPatchRequest(null, null, null, null, List.of()), VENUE_ID))
                .isInstanceOf(InvalidEventException.class)
                .hasMessageContaining("must have at least one genre");
    }

    // ------------------------------------------------------------- delete

    @Test
    void deleteEvent_deletesTheRowAndFlushesBeforeRemovingTheFiles() {
        Event event = withGenre(event());
        event.getImages().add(image(event, 8L, "events/42/key"));
        given(eventRepository.findWithImagesById(EVENT_ID)).willReturn(Optional.of(event));

        eventService.deleteEvent(EVENT_ID, VENUE_ID);

        InOrder order = inOrder(eventRepository, imageStorage);
        order.verify(eventRepository).delete(event);
        order.verify(eventRepository).flush();
        order.verify(imageStorage).deleteAll("events/42/key");
    }

    @Test
    void deleteEvent_doesNotFailWhenFileDeletionFails() {
        Event event = withGenre(event());
        event.getImages().add(image(event, 8L, "events/42/key"));
        given(eventRepository.findWithImagesById(EVENT_ID)).willReturn(Optional.of(event));
        willThrow(new MediaStorageException("disk unavailable", new IOException("boom")))
                .given(imageStorage).deleteAll("events/42/key");

        assertThatCode(() -> eventService.deleteEvent(EVENT_ID, VENUE_ID)).doesNotThrowAnyException();

        verify(eventRepository).delete(event);
        verify(eventRepository).flush();
        verify(imageStorage).deleteAll("events/42/key");
    }

    @Test
    void deleteEvent_throws404WhenAnotherAccountOwnsTheEvent() {
        Event event = withGenre(event());
        given(eventRepository.findWithImagesById(EVENT_ID)).willReturn(Optional.of(event));
        given(venueSummaryProvider.isOwnedBy(VENUE_PROFILE_ID, OTHER_ACCOUNT_ID)).willReturn(false);

        assertThatThrownBy(() -> eventService.deleteEvent(EVENT_ID, OTHER_ACCOUNT_ID))
                .isInstanceOf(EventNotFoundException.class);

        verify(eventRepository, never()).delete(any(Event.class));
        verify(imageStorage, never()).deleteAll(any());
    }

    @Test
    void deleteEvent_doesNotDeleteFilesWhenTheDatabaseDeleteFails() {
        Event event = withGenre(event());
        event.getImages().add(image(event, 8L, "events/42/key"));
        given(eventRepository.findWithImagesById(EVENT_ID)).willReturn(Optional.of(event));
        willThrow(new RuntimeException("database unavailable")).given(eventRepository).flush();

        assertThatThrownBy(() -> eventService.deleteEvent(EVENT_ID, VENUE_ID))
                .isInstanceOf(RuntimeException.class)
                .hasMessage("database unavailable");

        verify(imageStorage, never()).deleteAll(any());
    }

    @Test
    void deleteImage_fromTheMiddleRenumbersTheRemainingImagesWithoutAGap() {
        Event event = withGenre(event());
        EventImage first = image(event, 8L, "events/42/first", (short) 1);
        EventImage second = image(event, 9L, "events/42/second", (short) 2);
        EventImage third = image(event, 10L, "events/42/third", (short) 3);
        event.getImages().addAll(List.of(first, second, third));
        given(eventRepository.findWithImagesById(EVENT_ID)).willReturn(Optional.of(event));

        eventService.deleteImage(EVENT_ID, 9L, VENUE_ID);

        assertThat(event.getImages()).extracting(EventImage::getPosition)
                .containsExactly((short) 1, (short) 2);
        assertThat(first.getPosition()).isEqualTo((short) 1);
        assertThat(third.getPosition()).isEqualTo((short) 2);
        verify(eventImageRepository).saveAndFlush(third);
    }

    @Test
    void deleteImage_ofPositionOnePromotesTheNextImageToTheCover() {
        Event event = withGenre(event());
        EventImage first = image(event, 8L, "events/42/first", (short) 1);
        EventImage second = image(event, 9L, "events/42/second", (short) 2);
        EventImage third = image(event, 10L, "events/42/third", (short) 3);
        event.getImages().addAll(List.of(first, second, third));
        given(eventRepository.findWithImagesById(EVENT_ID)).willReturn(Optional.of(event));

        eventService.deleteImage(EVENT_ID, 8L, VENUE_ID);

        assertThat(second.getPosition()).isEqualTo((short) 1);
        assertThat(third.getPosition()).isEqualTo((short) 2);
    }

    @Test
    void reorderImages_appliesTheExactRequestedOrder() {
        Event event = withGenre(event());
        EventImage first = image(event, 8L, "events/42/first", (short) 1);
        EventImage second = image(event, 9L, "events/42/second", (short) 2);
        EventImage third = image(event, 10L, "events/42/third", (short) 3);
        event.getImages().addAll(List.of(first, second, third));
        given(eventRepository.findWithImagesById(EVENT_ID)).willReturn(Optional.of(event));

        Event reordered = withGenre(event());
        reordered.getImages().addAll(List.of(
                image(reordered, 10L, "events/42/third", (short) 1),
                image(reordered, 8L, "events/42/first", (short) 2),
                image(reordered, 9L, "events/42/second", (short) 3)));
        given(eventRepository.findWithCityById(EVENT_ID)).willReturn(Optional.of(reordered));
        given(venueSummaryProvider.summariesFor(Set.of(VENUE_PROFILE_ID))).willReturn(Map.of());

        EventResponse response =
                eventService.reorderImages(EVENT_ID, VENUE_ID, List.of(10L, 8L, 9L));

        assertThat(response.images()).extracting(EventImageResponse::id)
                .containsExactly(10L, 8L, 9L);
        assertThat(response.images()).extracting(EventImageResponse::position)
                .containsExactly(1, 2, 3);
        verify(eventImageRepository).deleteAllByEventId(EVENT_ID);
        verify(eventImageRepository).insertWithId(
                10L, EVENT_ID, "events/42/third", (short) 1, 1000, 500, third.getCreatedAt());
        verify(eventImageRepository).insertWithId(
                8L, EVENT_ID, "events/42/first", (short) 2, 1000, 500, first.getCreatedAt());
        verify(eventImageRepository).insertWithId(
                9L, EVENT_ID, "events/42/second", (short) 3, 1000, 500, second.getCreatedAt());
    }

    @Test
    void reorderImages_rejectsDuplicates() {
        Event event = withGenre(event());
        event.getImages().addAll(List.of(
                image(event, 8L, "events/42/first", (short) 1),
                image(event, 9L, "events/42/second", (short) 2)));
        given(eventRepository.findWithImagesById(EVENT_ID)).willReturn(Optional.of(event));

        assertThatThrownBy(() -> eventService.reorderImages(
                EVENT_ID, VENUE_ID, List.of(8L, 8L)))
                .isInstanceOf(InvalidEventImageOrderException.class)
                .isInstanceOf(InvalidRequestException.class)
                .hasMessageContaining("duplicates");

        verify(eventImageRepository, never()).deleteAllByEventId(any());
    }

    @Test
    void reorderImages_rejectsTheWrongCount() {
        Event event = withGenre(event());
        event.getImages().addAll(List.of(
                image(event, 8L, "events/42/first", (short) 1),
                image(event, 9L, "events/42/second", (short) 2)));
        given(eventRepository.findWithImagesById(EVENT_ID)).willReturn(Optional.of(event));

        assertThatThrownBy(() -> eventService.reorderImages(
                EVENT_ID, VENUE_ID, List.of(8L)))
                .isInstanceOf(InvalidEventImageOrderException.class)
                .hasMessageContaining("exactly");
    }

    @Test
    void reorderImages_rejectsAnIdFromAnotherEvent() {
        Event event = withGenre(event());
        event.getImages().addAll(List.of(
                image(event, 8L, "events/42/first", (short) 1),
                image(event, 9L, "events/42/second", (short) 2)));
        given(eventRepository.findWithImagesById(EVENT_ID)).willReturn(Optional.of(event));

        assertThatThrownBy(() -> eventService.reorderImages(
                EVENT_ID, VENUE_ID, List.of(8L, 99L)))
                .isInstanceOf(InvalidEventImageOrderException.class)
                .hasMessageContaining("this event");
    }

    @Test
    void reorderImages_rejectsAnEmptyList() {
        Event event = withGenre(event());
        event.getImages().add(image(event, 8L, "events/42/first", (short) 1));
        given(eventRepository.findWithImagesById(EVENT_ID)).willReturn(Optional.of(event));

        assertThatThrownBy(() -> eventService.reorderImages(
                EVENT_ID, VENUE_ID, List.of()))
                .isInstanceOf(InvalidEventImageOrderException.class)
                .hasMessageContaining("empty");
    }

    @Test
    void reorderImages_throws404ForAnotherAccountsEvent() {
        Event event = withGenre(event());
        event.getImages().add(image(event, 8L, "events/42/first", (short) 1));
        given(eventRepository.findWithImagesById(EVENT_ID)).willReturn(Optional.of(event));
        given(venueSummaryProvider.isOwnedBy(VENUE_PROFILE_ID, OTHER_ACCOUNT_ID)).willReturn(false);

        assertThatThrownBy(() -> eventService.reorderImages(
                EVENT_ID, OTHER_ACCOUNT_ID, List.of(8L)))
                .isInstanceOf(EventNotFoundException.class);

        verify(eventImageRepository, never()).deleteAllByEventId(any());
    }

    @Test
    void reorderImages_allowsANoOpOrder() {
        Event event = withGenre(event());
        event.getImages().addAll(List.of(
                image(event, 8L, "events/42/first", (short) 1),
                image(event, 9L, "events/42/second", (short) 2)));
        given(eventRepository.findWithImagesById(EVENT_ID)).willReturn(Optional.of(event));
        given(venueSummaryProvider.summariesFor(Set.of(VENUE_PROFILE_ID))).willReturn(Map.of());

        EventResponse response =
                eventService.reorderImages(EVENT_ID, VENUE_ID, List.of(8L, 9L));

        assertThat(response.images()).extracting(EventImageResponse::id)
                .containsExactly(8L, 9L);
        verify(eventImageRepository, never()).deleteAllByEventId(any());
    }

    private static EventImage image(Event event, Long id, String objectKey) {
        return image(event, id, objectKey, (short) 1);
    }

    private static EventImage image(Event event, Long id, String objectKey, short position) {
        return EventImage.builder()
                .id(id)
                .event(event)
                .objectKey(objectKey)
                .position(position)
                .width(1000)
                .height(500)
                .createdAt(Instant.now())
                .build();
    }

    // -------------------------------------------------------------- filters

    @Test
    void getFilters_returnsGenresCitiesAndDateRangeNormalizedToSast() {
        given(genreService.getGenres()).willReturn(List.of(new GenreResponse(1L, "Amapiano")));
        given(cityService.getCities()).willReturn(List.of(new CityResponse(CITY_ID, "Cape Town")));
        given(eventRepository.findMinEventDate()).willReturn(OffsetDateTime.parse("2026-10-01T17:00:00Z"));
        given(eventRepository.findMaxEventDate()).willReturn(OffsetDateTime.parse("2026-10-30T17:00:00Z"));

        EventFiltersResponse filters = eventService.getFilters();

        assertThat(filters.genres()).containsExactly(new GenreResponse(1L, "Amapiano"));
        assertThat(filters.cities()).containsExactly(new CityResponse(CITY_ID, "Cape Town"));
        assertThat(filters.dateRange()).isEqualTo(new EventDateRangeResponse(
                OffsetDateTime.parse("2026-10-01T19:00:00+02:00"),
                OffsetDateTime.parse("2026-10-30T19:00:00+02:00")));
    }

    @Test
    void getFilters_returnsNoDateRangeWhenThereAreNoEvents() {
        given(genreService.getGenres()).willReturn(List.of());
        given(cityService.getCities()).willReturn(List.of());
        given(eventRepository.findMinEventDate()).willReturn(null);
        given(eventRepository.findMaxEventDate()).willReturn(null);

        EventFiltersResponse filters = eventService.getFilters();

        assertThat(filters.genres()).isEmpty();
        assertThat(filters.cities()).isEmpty();
        assertThat(filters.dateRange()).isNull();
    }

    // --------------------------------------------------------------- images

    @Test
    void addImage_storesVariantsPersistsFirstFreePositionAndMapsResponse() {
        Event event = Event.builder()
                .id(EVENT_ID)
                .venueProfileId(VENUE_PROFILE_ID)
                .city(city())
                .title("Live Jazz Night")
                .eventDate(futureDate())
                .build();
        event.getImages().add(image(event, 7L, "events/42/first"));
        given(eventRepository.findWithImagesById(EVENT_ID)).willReturn(Optional.of(event));
        given(eventRepository.findWithImagesByIdForUpdate(EVENT_ID)).willReturn(Optional.of(event));

        MultipartFile file = new MockMultipartFile(
                "file", "photo.jpg", "image/jpeg", "image-bytes".getBytes(StandardCharsets.UTF_8));
        ProcessedImage processed = new ProcessedImage(1000, 500, List.of(
                new ProcessedVariant("card", 480, 240, new byte[] {1}),
                new ProcessedVariant("medium", 960, 480, new byte[] {2})));
        given(imageProcessor.process(file)).willReturn(processed);
        given(imageStorage.store(ImageNamespace.EVENTS, EVENT_ID, processed.variants()))
                .willReturn("events/42/new");
        given(eventImageRepository.saveAndFlush(any(EventImage.class))).willAnswer(invocation -> {
            EventImage image = invocation.getArgument(0);
            image.setId(9L);
            return image;
        });
        given(mediaUrlBuilder.url("events/42/new", 480)).willReturn("/media/events/42/new-480.jpg");
        given(mediaUrlBuilder.url("events/42/new", 960)).willReturn("/media/events/42/new-960.jpg");

        EventImageResponse response = eventService.addImage(EVENT_ID, file, VENUE_ID);

        assertThat(response.id()).isEqualTo(9L);
        assertThat(response.position()).isEqualTo(2);
        assertThat(response.width()).isEqualTo(1000);
        assertThat(response.height()).isEqualTo(500);
        assertThat(response.variants()).extracting(variant -> variant.size())
                .containsExactly("card", "medium");

        ArgumentCaptor<EventImage> captor = ArgumentCaptor.forClass(EventImage.class);
        verify(eventImageRepository).saveAndFlush(captor.capture());
        assertThat(captor.getValue().getObjectKey()).isEqualTo("events/42/new");
        assertThat(captor.getValue().getPosition()).isEqualTo((short) 2);
        assertThat(captor.getValue().getWidth()).isEqualTo(1000);
        assertThat(captor.getValue().getHeight()).isEqualTo(500);
        assertThat(captor.getValue().getCreatedAt()).isNotNull();
    }

    @Test
    void addImage_throws404WhenEventDoesNotExist() {
        given(eventRepository.findWithImagesById(404L)).willReturn(Optional.empty());

        assertThatThrownBy(() -> eventService.addImage(404L, null, VENUE_ID))
                .isInstanceOf(EventNotFoundException.class);

        verify(imageProcessor, never()).process(any());
    }

    @Test
    void addImage_throws403WhenTheAccountDoesNotOwnTheEvent() {
        Event event = Event.builder().id(EVENT_ID).venueProfileId(VENUE_PROFILE_ID).city(city()).build();
        given(eventRepository.findWithImagesById(EVENT_ID)).willReturn(Optional.of(event));
        given(venueSummaryProvider.isOwnedBy(VENUE_PROFILE_ID, OTHER_ACCOUNT_ID)).willReturn(false);

        assertThatThrownBy(() -> eventService.addImage(EVENT_ID, null, OTHER_ACCOUNT_ID))
                .isInstanceOf(EventForbiddenException.class);

        verify(imageProcessor, never()).process(any());
    }

    @Test
    void addImage_throws400WhenEventAlreadyHasThreeImages() {
        Event event = Event.builder().id(EVENT_ID).venueProfileId(VENUE_PROFILE_ID).city(city()).build();
        for (short position = 1; position <= 3; position++) {
            event.getImages().add(EventImage.builder()
                    .id((long) position)
                    .event(event)
                    .objectKey("events/42/" + position)
                    .position(position)
                    .width(800)
                    .height(600)
                    .createdAt(Instant.now())
                    .build());
        }
        given(eventRepository.findWithImagesById(EVENT_ID)).willReturn(Optional.of(event));

        assertThatThrownBy(() -> eventService.addImage(EVENT_ID, null, VENUE_ID))
                .isInstanceOf(InvalidEventException.class)
                .hasMessageContaining("at most 3 images");

        verify(imageProcessor, never()).process(any());
        verify(imageStorage, never()).store(any(ImageNamespace.class), any(), anyList());
    }

    @Test
    void addImage_deletesWrittenFilesWhenPersistenceFails() {
        Event event = Event.builder().id(EVENT_ID).venueProfileId(VENUE_PROFILE_ID).city(city()).build();
        given(eventRepository.findWithImagesById(EVENT_ID)).willReturn(Optional.of(event));
        given(eventRepository.findWithImagesByIdForUpdate(EVENT_ID)).willReturn(Optional.of(event));

        MultipartFile file = new MockMultipartFile(
                "file", "photo.jpg", "image/jpeg", "image-bytes".getBytes(StandardCharsets.UTF_8));
        ProcessedImage processed = new ProcessedImage(1000, 500,
                List.of(new ProcessedVariant("card", 480, 240, new byte[] {1})));
        given(imageProcessor.process(file)).willReturn(processed);
        given(imageStorage.store(ImageNamespace.EVENTS, EVENT_ID, processed.variants()))
                .willReturn("events/42/new");
        given(eventImageRepository.saveAndFlush(any(EventImage.class)))
                .willThrow(new RuntimeException("database unavailable"));

        assertThatThrownBy(() -> eventService.addImage(EVENT_ID, file, VENUE_ID))
                .isInstanceOf(RuntimeException.class)
                .hasMessage("database unavailable");

        verify(imageStorage).deleteAll("events/42/new");
    }

    @Test
    void addImage_deletesWrittenFilesWhenTheLockedRecheckFindsNoFreeSlot() {
        Event event = Event.builder().id(EVENT_ID).venueProfileId(VENUE_PROFILE_ID).city(city()).build();
        given(eventRepository.findWithImagesById(EVENT_ID)).willReturn(Optional.of(event));

        MultipartFile file = new MockMultipartFile(
                "file", "photo.jpg", "image/jpeg", "image-bytes".getBytes(StandardCharsets.UTF_8));
        ProcessedImage processed = new ProcessedImage(1000, 500,
                List.of(new ProcessedVariant("card", 480, 240, new byte[] {1})));
        given(imageProcessor.process(file)).willReturn(processed);
        given(imageStorage.store(ImageNamespace.EVENTS, EVENT_ID, processed.variants()))
                .willReturn("events/42/new");

        // Another upload filled all three positions while phase 2 was running.
        Event lockedEvent = Event.builder().id(EVENT_ID).venueProfileId(VENUE_PROFILE_ID).city(city()).build();
        for (short position = 1; position <= 3; position++) {
            lockedEvent.getImages().add(EventImage.builder()
                    .id((long) position)
                    .event(lockedEvent)
                    .objectKey("events/42/" + position)
                    .position(position)
                    .width(800)
                    .height(600)
                    .createdAt(Instant.now())
                    .build());
        }
        given(eventRepository.findWithImagesByIdForUpdate(EVENT_ID)).willReturn(Optional.of(lockedEvent));

        assertThatThrownBy(() -> eventService.addImage(EVENT_ID, file, VENUE_ID))
                .isInstanceOf(InvalidEventException.class)
                .hasMessageContaining("at most 3 images");

        verify(imageStorage).deleteAll("events/42/new");
    }

    @Test
    void deleteImage_removesTheRowAndAllVariantFiles() {
        Event event = Event.builder().id(EVENT_ID).venueProfileId(VENUE_PROFILE_ID).city(city()).build();
        EventImage image = image(event, 8L, "events/42/key");
        event.getImages().add(image);
        given(eventRepository.findWithImagesById(EVENT_ID)).willReturn(Optional.of(event));

        eventService.deleteImage(EVENT_ID, 8L, VENUE_ID);

        InOrder order = inOrder(eventImageRepository, imageStorage);
        order.verify(eventImageRepository).delete(image);
        order.verify(eventImageRepository).flush();
        order.verify(imageStorage).deleteAll("events/42/key");
        assertThat(event.getImages()).isEmpty();
    }

    @Test
    void deleteImage_doesNotDeleteFilesWhenTheDatabaseDeleteFails() {
        Event event = Event.builder().id(EVENT_ID).venueProfileId(VENUE_PROFILE_ID).city(city()).build();
        EventImage image = image(event, 8L, "events/42/key");
        event.getImages().add(image);
        given(eventRepository.findWithImagesById(EVENT_ID)).willReturn(Optional.of(event));
        willThrow(new RuntimeException("database unavailable")).given(eventImageRepository).flush();

        assertThatThrownBy(() -> eventService.deleteImage(EVENT_ID, 8L, VENUE_ID))
                .isInstanceOf(RuntimeException.class)
                .hasMessage("database unavailable");

        verify(imageStorage, never()).deleteAll(any());
    }

    @Test
    void deleteImage_doesNotFailTheRequestWhenFileDeletionFails() {
        Event event = Event.builder().id(EVENT_ID).venueProfileId(VENUE_PROFILE_ID).city(city()).build();
        EventImage image = image(event, 8L, "events/42/key");
        event.getImages().add(image);
        given(eventRepository.findWithImagesById(EVENT_ID)).willReturn(Optional.of(event));
        willThrow(new MediaStorageException("disk unavailable", new IOException("boom")))
                .given(imageStorage).deleteAll("events/42/key");

        assertThatCode(() -> eventService.deleteImage(EVENT_ID, 8L, VENUE_ID)).doesNotThrowAnyException();

        verify(eventImageRepository).delete(image);
        verify(eventImageRepository).flush();
        verify(imageStorage).deleteAll("events/42/key");
    }

    @Test
    void deleteImage_throws404WhenImageDoesNotBelongToTheEvent() {
        Event event = Event.builder().id(EVENT_ID).venueProfileId(VENUE_PROFILE_ID).city(city()).build();
        given(eventRepository.findWithImagesById(EVENT_ID)).willReturn(Optional.of(event));

        assertThatThrownBy(() -> eventService.deleteImage(EVENT_ID, 8L, VENUE_ID))
                .isInstanceOf(EventImageNotFoundException.class);

        verify(eventImageRepository, never()).delete(any(EventImage.class));
        verify(imageStorage, never()).deleteAll(any());
    }
}
