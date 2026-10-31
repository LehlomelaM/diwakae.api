package co.za.diwakae.event;

import co.za.diwakae.city.City;
import co.za.diwakae.city.CityRepository;
import co.za.diwakae.event.dto.EventGenreResponse;
import co.za.diwakae.event.dto.EventPatchRequest;
import co.za.diwakae.event.dto.EventRequest;
import co.za.diwakae.event.dto.EventResponse;
import co.za.diwakae.event.image.MediaUrlBuilder;
import co.za.diwakae.genre.Genre;
import co.za.diwakae.genre.GenreRepository;
import co.za.diwakae.user.Role;
import co.za.diwakae.user.User;
import co.za.diwakae.user.UserAccountService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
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
    private CityRepository cityRepository;

    @Mock
    private GenreRepository genreRepository;

    @Mock
    private UserAccountService userAccountService;

    @Mock
    private EventImageService eventImageService;

    @Mock
    private VenueSummaryProvider venueSummaryProvider;

    @Mock
    private MediaUrlBuilder mediaUrlBuilder;

    private EventService eventService;

    private static final String VENUE_NAME = "The Venue";
    private static final long VENUE_ID = 1L;
    private static final long VENUE_PROFILE_ID = 500L;
    private static final long OTHER_ACCOUNT_ID = 99L;
    private static final long EVENT_ID = 42L;
    private static final long CITY_ID = 7L;

    @BeforeEach
    void setUp() {
        eventService = new EventService(
                eventRepository, cityRepository, genreRepository, userAccountService,
                new EventAccess(Optional.of(venueSummaryProvider)),
                new EventResponseMapper(Optional.of(venueSummaryProvider), mediaUrlBuilder),
                eventImageService, new NoOpTransactionManager());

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
        public void commit(TransactionStatus transactionStatus) {
        }

        @Override
        public void rollback(TransactionStatus transactionStatus) {
        }
    }

    private User venue() {
        return User.builder()
                .id(VENUE_ID)
                .email("venue@example.com")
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
        given(userAccountService.findById(VENUE_ID)).willReturn(Optional.of(venue()));
        given(cityRepository.findById(CITY_ID)).willReturn(Optional.of(city()));
        given(genreRepository.findAllById(List.of(1L))).willReturn(List.of(genre(1L, "Amapiano")));
        given(venueSummaryProvider.summariesFor(Set.of(VENUE_PROFILE_ID)))
                .willReturn(Map.of(VENUE_PROFILE_ID,
                        new VenueSummary(VENUE_NAME, VenueSummary.NO_IMAGE)));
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
        assertThat(response.eventDate()).isEqualTo(
                requestedDate.withOffsetSameInstant(ZoneOffset.ofHours(2)));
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
        given(userAccountService.findById(VENUE_ID)).willReturn(Optional.of(venue()));
        given(venueSummaryProvider.isOwnedBy(VENUE_PROFILE_ID, VENUE_ID)).willReturn(false);

        assertThatThrownBy(() -> eventService.createEvent(
                new EventRequest("Live Jazz Night", null, futureDate(), CITY_ID,
                        VENUE_PROFILE_ID, List.of(1L)),
                VENUE_ID))
                .isInstanceOf(VenueNotOwnedException.class)
                .hasMessage("Venue not found");

        verify(cityRepository, never()).findById(anyLong());
        verify(eventRepository, never()).save(any(Event.class));
    }

    @Test
    void createEvent_throws404WhenTheVenuePageIsMissing() {
        given(userAccountService.findById(VENUE_ID)).willReturn(Optional.of(venue()));

        assertThatThrownBy(() -> eventService.createEvent(
                new EventRequest("Live Jazz Night", null, futureDate(), CITY_ID, null, List.of(1L)),
                VENUE_ID))
                .isInstanceOf(VenueNotOwnedException.class);

        verify(eventRepository, never()).save(any(Event.class));
    }

    @Test
    void createEvent_throws400WhenGenreIdsIsNull() {
        given(userAccountService.findById(VENUE_ID)).willReturn(Optional.of(venue()));
        given(cityRepository.findById(CITY_ID)).willReturn(Optional.of(city()));

        assertThatThrownBy(() -> eventService.createEvent(
                new EventRequest("Live Jazz Night", null, futureDate(), CITY_ID,
                        VENUE_PROFILE_ID, null),
                VENUE_ID))
                .isInstanceOf(InvalidEventException.class)
                .hasMessageContaining("must have at least one genre");

        verify(eventRepository, never()).save(any(Event.class));
    }

    @Test
    void createEvent_throws400WhenGenreIdsIsEmpty() {
        given(userAccountService.findById(VENUE_ID)).willReturn(Optional.of(venue()));
        given(cityRepository.findById(CITY_ID)).willReturn(Optional.of(city()));

        assertThatThrownBy(() -> eventService.createEvent(
                new EventRequest("Live Jazz Night", null, futureDate(), CITY_ID,
                        VENUE_PROFILE_ID, List.of()),
                VENUE_ID))
                .isInstanceOf(InvalidEventException.class)
                .hasMessageContaining("must have at least one genre");

        verify(eventRepository, never()).save(any(Event.class));
    }

    @Test
    void createEvent_withGenres_persistsRequestOrderAsPositionsAndMarksPositionOneAsMain() {
        given(userAccountService.findById(VENUE_ID)).willReturn(Optional.of(venue()));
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
                new EventRequest("Live Jazz Night", null, futureDate(), CITY_ID,
                        VENUE_PROFILE_ID, List.of(1L, 2L)),
                VENUE_ID);

        assertThat(response.genres()).extracting(EventGenreResponse::genreId).containsExactly(1L, 2L);
        assertThat(response.genres()).extracting(EventGenreResponse::genreName)
                .containsExactly("Amapiano", "House");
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
        given(userAccountService.findById(VENUE_ID)).willReturn(Optional.of(venue()));
        given(cityRepository.findById(CITY_ID)).willReturn(Optional.of(city()));

        assertThatThrownBy(() -> eventService.createEvent(
                new EventRequest("Live Jazz Night", null, futureDate(), CITY_ID,
                        VENUE_PROFILE_ID, List.of(1L, 1L)),
                VENUE_ID))
                .isInstanceOf(InvalidEventException.class)
                .hasMessageContaining("Duplicate genre ids");

        verify(eventRepository, never()).save(any(Event.class));
    }

    @Test
    void createEvent_throws400ForUnknownGenreId() {
        given(userAccountService.findById(VENUE_ID)).willReturn(Optional.of(venue()));
        given(cityRepository.findById(CITY_ID)).willReturn(Optional.of(city()));
        given(genreRepository.findAllById(List.of(1L, 99L))).willReturn(List.of(genre(1L, "Amapiano")));

        assertThatThrownBy(() -> eventService.createEvent(
                new EventRequest("Live Jazz Night", null, futureDate(), CITY_ID,
                        VENUE_PROFILE_ID, List.of(1L, 99L)),
                VENUE_ID))
                .isInstanceOf(InvalidEventException.class)
                .hasMessageContaining("Unknown genre id: 99");

        verify(eventRepository, never()).save(any(Event.class));
    }

    @Test
    void createEvent_throws400ForMoreThanThreeGenreIds() {
        given(userAccountService.findById(VENUE_ID)).willReturn(Optional.of(venue()));
        given(cityRepository.findById(CITY_ID)).willReturn(Optional.of(city()));

        assertThatThrownBy(() -> eventService.createEvent(
                new EventRequest("Live Jazz Night", null, futureDate(), CITY_ID,
                        VENUE_PROFILE_ID, List.of(1L, 2L, 3L, 4L)),
                VENUE_ID))
                .isInstanceOf(InvalidEventException.class)
                .hasMessageContaining("at most 3 genres");

        verify(eventRepository, never()).save(any(Event.class));
    }

    @Test
    void createEvent_throws401WhenAuthenticatedVenueNotFound() {
        given(userAccountService.findById(OTHER_ACCOUNT_ID)).willReturn(Optional.empty());

        assertThatThrownBy(() -> eventService.createEvent(
                new EventRequest("Live Jazz Night", null, futureDate(), CITY_ID,
                        VENUE_PROFILE_ID, null),
                OTHER_ACCOUNT_ID))
                .isInstanceOf(VenueAccountMissingException.class);

        verify(cityRepository, never()).findById(anyLong());
        verify(eventRepository, never()).save(any(Event.class));
    }

    @Test
    void createEvent_throws400WhenCityDoesNotExist() {
        given(userAccountService.findById(VENUE_ID)).willReturn(Optional.of(venue()));
        given(cityRepository.findById(CITY_ID)).willReturn(Optional.empty());

        assertThatThrownBy(() -> eventService.createEvent(
                new EventRequest("Live Jazz Night", null, futureDate(), CITY_ID,
                        VENUE_PROFILE_ID, null),
                VENUE_ID))
                .isInstanceOf(InvalidEventException.class)
                .hasMessageContaining("Unknown city id");

        verify(eventRepository, never()).save(any(Event.class));
    }

    @Test
    void createEvent_throws400WhenEventDateIsInThePast() {
        given(userAccountService.findById(VENUE_ID)).willReturn(Optional.of(venue()));

        OffsetDateTime pastDate = OffsetDateTime.now().minusDays(1);

        assertThatThrownBy(() -> eventService.createEvent(
                new EventRequest("Live Jazz Night", null, pastDate, CITY_ID,
                        VENUE_PROFILE_ID, List.of(1L)),
                VENUE_ID))
                .isInstanceOf(InvalidEventException.class)
                .hasMessageContaining("eventDate must be in the future");

        verify(cityRepository, never()).findById(anyLong());
        verify(genreRepository, never()).findAllById(anyList());
        verify(eventRepository, never()).save(any(Event.class));
    }

    @Test
    void createEvent_throws400WhenEventDateIsJustBeforeNow() {
        given(userAccountService.findById(VENUE_ID)).willReturn(Optional.of(venue()));

        OffsetDateTime justPast = OffsetDateTime.now().minusNanos(1);

        assertThatThrownBy(() -> eventService.createEvent(
                new EventRequest("Live Jazz Night", null, justPast, CITY_ID,
                        VENUE_PROFILE_ID, List.of(1L)),
                VENUE_ID))
                .isInstanceOf(InvalidEventException.class)
                .hasMessageContaining("eventDate must be in the future");

        verify(eventRepository, never()).save(any(Event.class));
    }

    @Test
    void createEvent_acceptsFutureEventDateWithNonSastClientOffset() {
        given(userAccountService.findById(VENUE_ID)).willReturn(Optional.of(venue()));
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
                new EventRequest("Live Jazz Night", null, clientDate, CITY_ID,
                        VENUE_PROFILE_ID, List.of(1L)), VENUE_ID);

        assertThat(response.eventDate())
                .isEqualTo(clientDate.withOffsetSameInstant(ZoneOffset.ofHours(2)));
        assertThat(response.eventDate().getOffset()).isEqualTo(ZoneOffset.ofHours(2));

        ArgumentCaptor<Event> captor = ArgumentCaptor.forClass(Event.class);
        verify(eventRepository).save(captor.capture());
        assertThat(captor.getValue().getEventDate())
                .isEqualTo(clientDate.withOffsetSameInstant(ZoneOffset.ofHours(2)));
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
        EventService serviceWithoutProvider = new EventService(
                eventRepository, cityRepository, genreRepository, userAccountService,
                new EventAccess(Optional.empty()),
                new EventResponseMapper(Optional.empty(), mediaUrlBuilder),
                eventImageService, new NoOpTransactionManager());
        given(eventRepository.findWithCityById(EVENT_ID)).willReturn(Optional.of(withGenre(event())));

        EventResponse response = serviceWithoutProvider.getEvent(EVENT_ID);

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
        assertThat(response.eventDate())
                .isEqualTo(originalDate.withOffsetSameInstant(ZoneOffset.ofHours(2)));
        assertThat(response.cityId()).isEqualTo(CITY_ID);
        assertThat(response.genres()).hasSize(1);
        verify(eventRepository, never()).saveAndFlush(any(Event.class));
        verify(cityRepository, never()).findById(anyLong());
        verify(genreRepository, never()).findAllById(anyList());
    }

    @Test
    void updateEvent_normalizesTheNewDateToSast() {
        Event event = withGenre(event());
        given(eventRepository.findWithCityById(EVENT_ID)).willReturn(Optional.of(event));

        OffsetDateTime newDate = OffsetDateTime.now(ZoneOffset.UTC).plusDays(10);

        EventResponse response = eventService.updateEvent(
                EVENT_ID, new EventPatchRequest(null, null, newDate, null, null), VENUE_ID);

        assertThat(response.eventDate())
                .isEqualTo(newDate.withOffsetSameInstant(ZoneOffset.ofHours(2)));
        assertThat(event.getEventDate())
                .isEqualTo(newDate.withOffsetSameInstant(ZoneOffset.ofHours(2)));
    }

    @Test
    void updateEvent_replacesTheGenresInRequestOrder() {
        Event event = withGenre(event());
        given(eventRepository.findWithCityById(EVENT_ID)).willReturn(Optional.of(event));
        given(genreRepository.findAllById(List.of(3L, 2L)))
                .willReturn(List.of(genre(2L, "House"), genre(3L, "Kwaito")));

        EventResponse response = eventService.updateEvent(
                EVENT_ID, new EventPatchRequest(null, null, null, null, List.of(3L, 2L)), VENUE_ID);

        assertThat(response.genres()).extracting(EventGenreResponse::genreId)
                .containsExactly(3L, 2L);
        assertThat(response.genres()).extracting(EventGenreResponse::position)
                .containsExactly(1, 2);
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
                EVENT_ID, new EventPatchRequest("Hijacked", null, null, null, null),
                OTHER_ACCOUNT_ID))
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

        InOrder order = inOrder(eventRepository, eventImageService);
        order.verify(eventRepository).delete(event);
        order.verify(eventRepository).flush();
        order.verify(eventImageService).removeStoredFiles(List.of("events/42/key"));
    }

    @Test
    void deleteEvent_throws404WhenAnotherAccountOwnsTheEvent() {
        Event event = withGenre(event());
        given(eventRepository.findWithImagesById(EVENT_ID)).willReturn(Optional.of(event));
        given(venueSummaryProvider.isOwnedBy(VENUE_PROFILE_ID, OTHER_ACCOUNT_ID)).willReturn(false);

        assertThatThrownBy(() -> eventService.deleteEvent(EVENT_ID, OTHER_ACCOUNT_ID))
                .isInstanceOf(EventNotFoundException.class);

        verify(eventRepository, never()).delete(any(Event.class));
        verify(eventImageService, never()).removeStoredFiles(anyList());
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

        verify(eventImageService, never()).removeStoredFiles(anyList());
    }

    private static EventImage image(Event event, Long id, String objectKey) {
        return EventImage.builder()
                .id(id)
                .event(event)
                .objectKey(objectKey)
                .position((short) 1)
                .width(1000)
                .height(500)
                .createdAt(Instant.now())
                .build();
    }
}
