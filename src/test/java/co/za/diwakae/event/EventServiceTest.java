package co.za.diwakae.event;

import co.za.diwakae.city.City;
import co.za.diwakae.city.CityRepository;
import co.za.diwakae.city.CityService;
import co.za.diwakae.city.dto.CityResponse;
import co.za.diwakae.event.dto.EventDateRangeResponse;
import co.za.diwakae.event.dto.EventFiltersResponse;
import co.za.diwakae.event.dto.EventGenreResponse;
import co.za.diwakae.event.dto.EventImageResponse;
import co.za.diwakae.event.dto.EventRequest;
import co.za.diwakae.event.dto.EventResponse;
import co.za.diwakae.event.image.ImageProcessor;
import co.za.diwakae.event.image.ImageStorage;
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
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.inOrder;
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

    private EventService eventService;

    private static final String VENUE_EMAIL = "venue@example.com";
    private static final String VENUE_NAME = "The Venue";
    private static final long VENUE_ID = 1L;
    private static final long MISSING_VENUE_ID = 99L;

    @BeforeEach
    void setUp() {
        eventService = new EventService(
                eventRepository, eventImageRepository, userRepository, cityRepository, genreRepository,
                cityService, genreService, imageProcessor, imageStorage, mediaUrlBuilder,
                new NoOpTransactionManager());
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
    void getEvents_mapsImagesWithOrderedVariantsAndRelativeUrls() {
        Event event = Event.builder()
                .id(42L)
                .venue(venue())
                .city(city())
                .title("Live Jazz Night")
                .eventDate(OffsetDateTime.parse("2026-10-01T19:00:00+02:00"))
                .build();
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

    @Test
    void addImage_storesVariantsPersistsFirstFreePositionAndMapsResponse() {
        Event event = Event.builder()
                .id(42L)
                .venue(venue())
                .city(city())
                .title("Live Jazz Night")
                .eventDate(futureDate())
                .build();
        event.getImages().add(EventImage.builder()
                .id(7L)
                .event(event)
                .objectKey("events/42/first")
                .position((short) 1)
                .width(1000)
                .height(500)
                .createdAt(Instant.now())
                .build());
        given(eventRepository.findWithImagesById(42L)).willReturn(Optional.of(event));
        given(eventRepository.findWithImagesByIdForUpdate(42L)).willReturn(Optional.of(event));

        MultipartFile file = new MockMultipartFile(
                "file", "photo.jpg", "image/jpeg", "image-bytes".getBytes(StandardCharsets.UTF_8));
        ProcessedImage processed = new ProcessedImage(1000, 500, List.of(
                new ProcessedVariant("card", 480, 240, new byte[] {1}),
                new ProcessedVariant("medium", 960, 480, new byte[] {2})));
        given(imageProcessor.process(file)).willReturn(processed);
        given(imageStorage.store(42L, processed.variants())).willReturn("events/42/new");
        given(eventImageRepository.saveAndFlush(any(EventImage.class))).willAnswer(invocation -> {
            EventImage image = invocation.getArgument(0);
            image.setId(9L);
            return image;
        });
        given(mediaUrlBuilder.url("events/42/new", 480)).willReturn("/media/events/42/new-480.jpg");
        given(mediaUrlBuilder.url("events/42/new", 960)).willReturn("/media/events/42/new-960.jpg");

        EventImageResponse response = eventService.addImage(42L, file, 1L);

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
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode())
                        .isEqualTo(HttpStatus.NOT_FOUND));

        verify(imageProcessor, never()).process(any());
    }

    @Test
    void addImage_throws403WhenVenueDoesNotOwnTheEvent() {
        Event event = Event.builder().id(42L).venue(venue()).city(city()).build();
        given(eventRepository.findWithImagesById(42L)).willReturn(Optional.of(event));

        assertThatThrownBy(() -> eventService.addImage(42L, null, 99L))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode())
                        .isEqualTo(HttpStatus.FORBIDDEN));

        verify(imageProcessor, never()).process(any());
    }

    @Test
    void addImage_throws400WhenEventAlreadyHasThreeImages() {
        Event event = Event.builder().id(42L).venue(venue()).city(city()).build();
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
        given(eventRepository.findWithImagesById(42L)).willReturn(Optional.of(event));

        assertThatThrownBy(() -> eventService.addImage(42L, null, VENUE_ID))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("at most 3 images")
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode())
                        .isEqualTo(HttpStatus.BAD_REQUEST));

        verify(imageProcessor, never()).process(any());
        verify(imageStorage, never()).store(any(), anyList());
    }

    @Test
    void addImage_deletesWrittenFilesWhenPersistenceFails() {
        Event event = Event.builder().id(42L).venue(venue()).city(city()).build();
        given(eventRepository.findWithImagesById(42L)).willReturn(Optional.of(event));
        given(eventRepository.findWithImagesByIdForUpdate(42L)).willReturn(Optional.of(event));

        MultipartFile file = new MockMultipartFile(
                "file", "photo.jpg", "image/jpeg", "image-bytes".getBytes(StandardCharsets.UTF_8));
        ProcessedImage processed = new ProcessedImage(1000, 500,
                List.of(new ProcessedVariant("card", 480, 240, new byte[] {1})));
        given(imageProcessor.process(file)).willReturn(processed);
        given(imageStorage.store(42L, processed.variants())).willReturn("events/42/new");
        given(eventImageRepository.saveAndFlush(any(EventImage.class)))
                .willThrow(new RuntimeException("database unavailable"));

        assertThatThrownBy(() -> eventService.addImage(42L, file, VENUE_ID))
                .isInstanceOf(RuntimeException.class)
                .hasMessage("database unavailable");

        verify(imageStorage).deleteAll("events/42/new");
    }

    @Test
    void addImage_deletesWrittenFilesWhenTheLockedRecheckFindsNoFreeSlot() {
        Event event = Event.builder().id(42L).venue(venue()).city(city()).build();
        given(eventRepository.findWithImagesById(42L)).willReturn(Optional.of(event));

        MultipartFile file = new MockMultipartFile(
                "file", "photo.jpg", "image/jpeg", "image-bytes".getBytes(StandardCharsets.UTF_8));
        ProcessedImage processed = new ProcessedImage(1000, 500,
                List.of(new ProcessedVariant("card", 480, 240, new byte[] {1})));
        given(imageProcessor.process(file)).willReturn(processed);
        given(imageStorage.store(42L, processed.variants())).willReturn("events/42/new");

        // Another upload filled all three positions while phase 2 was running.
        Event lockedEvent = Event.builder().id(42L).venue(venue()).city(city()).build();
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
        given(eventRepository.findWithImagesByIdForUpdate(42L)).willReturn(Optional.of(lockedEvent));

        assertThatThrownBy(() -> eventService.addImage(42L, file, VENUE_ID))
                .isInstanceOf(ResponseStatusException.class)
                .hasMessageContaining("at most 3 images")
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode())
                        .isEqualTo(HttpStatus.BAD_REQUEST));

        verify(imageStorage).deleteAll("events/42/new");
    }

    @Test
    void deleteImage_removesTheRowAndAllVariantFiles() {
        Event event = Event.builder().id(42L).venue(venue()).city(city()).build();
        EventImage image = EventImage.builder()
                .id(8L)
                .event(event)
                .objectKey("events/42/key")
                .position((short) 1)
                .width(1000)
                .height(500)
                .createdAt(Instant.now())
                .build();
        event.getImages().add(image);
        given(eventRepository.findWithImagesById(42L)).willReturn(Optional.of(event));

        eventService.deleteImage(42L, 8L, VENUE_ID);

        InOrder order = inOrder(eventImageRepository, imageStorage);
        order.verify(eventImageRepository).delete(image);
        order.verify(eventImageRepository).flush();
        order.verify(imageStorage).deleteAll("events/42/key");
        assertThat(event.getImages()).isEmpty();
    }

    @Test
    void deleteImage_doesNotDeleteFilesWhenTheDatabaseDeleteFails() {
        Event event = Event.builder().id(42L).venue(venue()).city(city()).build();
        EventImage image = EventImage.builder()
                .id(8L)
                .event(event)
                .objectKey("events/42/key")
                .position((short) 1)
                .width(1000)
                .height(500)
                .createdAt(Instant.now())
                .build();
        event.getImages().add(image);
        given(eventRepository.findWithImagesById(42L)).willReturn(Optional.of(event));
        org.mockito.BDDMockito.willThrow(new RuntimeException("database unavailable"))
                .given(eventImageRepository).flush();

        assertThatThrownBy(() -> eventService.deleteImage(42L, 8L, VENUE_ID))
                .isInstanceOf(RuntimeException.class)
                .hasMessage("database unavailable");

        verify(imageStorage, never()).deleteAll(any());
    }

    @Test
    void deleteImage_doesNotFailTheRequestWhenFileDeletionFails() {
        Event event = Event.builder().id(42L).venue(venue()).city(city()).build();
        EventImage image = EventImage.builder()
                .id(8L)
                .event(event)
                .objectKey("events/42/key")
                .position((short) 1)
                .width(1000)
                .height(500)
                .createdAt(Instant.now())
                .build();
        event.getImages().add(image);
        given(eventRepository.findWithImagesById(42L)).willReturn(Optional.of(event));
        org.mockito.BDDMockito.willThrow(new ResponseStatusException(
                        HttpStatus.INTERNAL_SERVER_ERROR, "disk unavailable"))
                .given(imageStorage).deleteAll("events/42/key");

        assertThatCode(() -> eventService.deleteImage(42L, 8L, VENUE_ID)).doesNotThrowAnyException();

        verify(eventImageRepository).delete(image);
        verify(eventImageRepository).flush();
        verify(imageStorage).deleteAll("events/42/key");
    }

    @Test
    void deleteImage_throws404WhenImageDoesNotBelongToTheEvent() {
        Event event = Event.builder().id(42L).venue(venue()).city(city()).build();
        given(eventRepository.findWithImagesById(42L)).willReturn(Optional.of(event));

        assertThatThrownBy(() -> eventService.deleteImage(42L, 8L, VENUE_ID))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode())
                        .isEqualTo(HttpStatus.NOT_FOUND));

        verify(eventImageRepository, never()).delete(any(EventImage.class));
        verify(imageStorage, never()).deleteAll(any());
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