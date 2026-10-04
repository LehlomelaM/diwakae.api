package co.za.diwakae.event;

import co.za.diwakae.city.City;
import co.za.diwakae.city.CityRepository;
import co.za.diwakae.event.dto.EventRequest;
import co.za.diwakae.event.dto.EventResponse;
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
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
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

    private EventService eventService;

    private static final String VENUE_EMAIL = "venue@example.com";
    private static final String VENUE_NAME = "The Venue";

    @BeforeEach
    void setUp() {
        eventService = new EventService(eventRepository, userRepository, cityRepository);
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

    @Test
    void createEvent_resolvesCityNormalizesDateAndMapsResponse() {
        given(userRepository.findByEmail(VENUE_EMAIL)).willReturn(Optional.of(venue()));
        given(cityRepository.findById(7L)).willReturn(Optional.of(city()));
        given(eventRepository.save(any(Event.class))).willAnswer(invocation -> {
            Event event = invocation.getArgument(0);
            event.setId(42L);
            return event;
        });

        EventResponse response = eventService.createEvent(
                new EventRequest("Live Jazz Night", "An evening of live jazz.",
                        OffsetDateTime.parse("2026-10-01T17:00:00Z"), 7L),
                VENUE_EMAIL);

        assertThat(response.id()).isEqualTo(42L);
        assertThat(response.title()).isEqualTo("Live Jazz Night");
        assertThat(response.description()).isEqualTo("An evening of live jazz.");
        assertThat(response.eventDate()).isEqualTo(OffsetDateTime.parse("2026-10-01T19:00:00+02:00"));
        assertThat(response.cityId()).isEqualTo(7L);
        assertThat(response.cityName()).isEqualTo("Cape Town");
        assertThat(response.venueId()).isEqualTo(1L);
        assertThat(response.venueEmail()).isEqualTo(VENUE_EMAIL);
        assertThat(response.venueName()).isEqualTo(VENUE_NAME);

        ArgumentCaptor<Event> captor = ArgumentCaptor.forClass(Event.class);
        verify(eventRepository).save(captor.capture());
        assertThat(captor.getValue().getCity().getId()).isEqualTo(7L);
        assertThat(captor.getValue().getVenue().getId()).isEqualTo(1L);
    }

    @Test
    void createEvent_throws401WhenAuthenticatedVenueNotFound() {
        given(userRepository.findByEmail(VENUE_EMAIL)).willReturn(Optional.empty());

        assertThatThrownBy(() -> eventService.createEvent(
                new EventRequest("Live Jazz Night", null, OffsetDateTime.now(), 7L), VENUE_EMAIL))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode())
                        .isEqualTo(HttpStatus.UNAUTHORIZED));

        verify(cityRepository, never()).findById(any());
        verify(eventRepository, never()).save(any(Event.class));
    }

    @Test
    void createEvent_throws400WhenCityDoesNotExist() {
        given(userRepository.findByEmail(VENUE_EMAIL)).willReturn(Optional.of(venue()));
        given(cityRepository.findById(7L)).willReturn(Optional.empty());

        assertThatThrownBy(() -> eventService.createEvent(
                new EventRequest("Live Jazz Night", null, OffsetDateTime.now(), 7L), VENUE_EMAIL))
                .isInstanceOf(ResponseStatusException.class)
                .satisfies(ex -> assertThat(((ResponseStatusException) ex).getStatusCode())
                        .isEqualTo(HttpStatus.BAD_REQUEST));

        verify(eventRepository, never()).save(any(Event.class));
    }

    @Test
    void getEvents_mapsPageToResponse() {
        Event event = Event.builder()
                .id(42L)
                .venue(venue())
                .city(city())
                .title("Live Jazz Night")
                .eventDate(OffsetDateTime.parse("2026-10-01T19:00:00+02:00"))
                .build();
        Page<Event> page = new PageImpl<>(List.of(event), PageRequest.of(0, 10), 1);
        given(eventRepository.findAll(any(Pageable.class))).willReturn(page);

        Page<EventResponse> response = eventService.getEvents(0, 10, null);

        assertThat(response.getTotalElements()).isEqualTo(1);
        EventResponse mapped = response.getContent().get(0);
        assertThat(mapped.id()).isEqualTo(42L);
        assertThat(mapped.title()).isEqualTo("Live Jazz Night");
        assertThat(mapped.cityId()).isEqualTo(7L);
        assertThat(mapped.cityName()).isEqualTo("Cape Town");
        assertThat(mapped.venueEmail()).isEqualTo(VENUE_EMAIL);
        assertThat(mapped.venueName()).isEqualTo(VENUE_NAME);
        verify(eventRepository, never()).findByCityId(any(), any(Pageable.class));
    }

    @Test
    void getEvents_withCityId_usesFilteredQueryAndKeepsTotalsFromFilter() {
        Event event = Event.builder()
                .id(42L)
                .venue(venue())
                .city(city())
                .title("Live Jazz Night")
                .eventDate(OffsetDateTime.parse("2026-10-01T19:00:00+02:00"))
                .build();
        Page<Event> page = new PageImpl<>(List.of(event), PageRequest.of(0, 1), 5);
        given(eventRepository.findByCityId(eq(7L), any(Pageable.class))).willReturn(page);

        Page<EventResponse> response = eventService.getEvents(0, 1, 7L);

        assertThat(response.getTotalElements()).isEqualTo(5);
        assertThat(response.getTotalPages()).isEqualTo(5);
        assertThat(response.getContent()).hasSize(1);
        assertThat(response.getContent().get(0).cityId()).isEqualTo(7L);

        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
        verify(eventRepository).findByCityId(eq(7L), pageableCaptor.capture());
        assertThat(pageableCaptor.getValue().getSort().getOrderFor("eventDate").getDirection())
                .isEqualTo(Sort.Direction.ASC);
        verify(eventRepository, never()).findAll(any(Pageable.class));
    }
}
