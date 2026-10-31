package co.za.diwakae.event;

import co.za.diwakae.city.City;
import co.za.diwakae.city.CityService;
import co.za.diwakae.city.dto.CityResponse;
import co.za.diwakae.event.dto.EventDateRangeResponse;
import co.za.diwakae.event.dto.EventFiltersResponse;
import co.za.diwakae.event.dto.EventImageResponse;
import co.za.diwakae.event.dto.EventResponse;
import co.za.diwakae.event.image.MediaUrlBuilder;
import co.za.diwakae.genre.Genre;
import co.za.diwakae.genre.GenreService;
import co.za.diwakae.genre.dto.GenreResponse;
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
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class EventFeedServiceTest {

    @Mock
    private EventRepository eventRepository;

    @Mock
    private GenreService genreService;

    @Mock
    private CityService cityService;

    @Mock
    private VenueSummaryProvider venueSummaryProvider;

    @Mock
    private MediaUrlBuilder mediaUrlBuilder;

    private EventFeedService eventFeedService;

    private static final String VENUE_NAME = "The Venue";
    private static final long VENUE_PROFILE_ID = 500L;
    private static final long EVENT_ID = 42L;
    private static final long CITY_ID = 7L;

    @BeforeEach
    void setUp() {
        eventFeedService = new EventFeedService(
                eventRepository, genreService, cityService,
                new EventResponseMapper(Optional.of(venueSummaryProvider), mediaUrlBuilder));
    }

    private static Specification<Event> anySpecification() {
        return any();
    }

    private City city() {
        return City.builder().id(CITY_ID).name("Cape Town").build();
    }

    private Genre genre(Long id, String name) {
        return Genre.builder().id(id).name(name).build();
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

    private Event withGenre(Event event) {
        event.getGenres().add(EventGenre.builder()
                .event(event)
                .genre(genre(1L, "Amapiano"))
                .position(1)
                .build());
        return event;
    }

    @Test
    void getEvents_appliesSpecificationAndSortsByEventDateAscending() {
        Page<Event> page = new PageImpl<>(List.of(withGenre(event())), PageRequest.of(0, 10), 1);
        given(eventRepository.findAll(anySpecification(), any(Pageable.class))).willReturn(page);
        given(venueSummaryProvider.summariesFor(Set.of(VENUE_PROFILE_ID)))
                .willReturn(Map.of(VENUE_PROFILE_ID,
                        new VenueSummary(VENUE_NAME, VenueSummary.NO_IMAGE)));

        Page<EventResponse> response = eventFeedService.getEvents(0, 10, EventFilter.empty());

        assertThat(response.getTotalElements()).isEqualTo(1);
        EventResponse mapped = response.getContent().get(0);
        assertThat(mapped.id()).isEqualTo(EVENT_ID);
        assertThat(mapped.title()).isEqualTo("Live Jazz Night");
        assertThat(mapped.cityId()).isEqualTo(CITY_ID);
        assertThat(mapped.cityName()).isEqualTo("Cape Town");
        assertThat(mapped.venueId()).isEqualTo(VENUE_PROFILE_ID);
        assertThat(mapped.venueName()).isEqualTo(VENUE_NAME);

        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
        verify(eventRepository).findAll(anySpecification(), pageableCaptor.capture());
        assertThat(pageableCaptor.getValue().getSort().getOrderFor("eventDate").getDirection())
                .isEqualTo(Sort.Direction.ASC);
    }

    @Test
    @SuppressWarnings("unchecked")
    void getEvents_withCityAndGenreFilter_usesSpecificationAndKeepsTotalsFromFilter() {
        Page<Event> page = new PageImpl<>(List.of(withGenre(event())), PageRequest.of(0, 1), 5);
        given(eventRepository.findAll(anySpecification(), any(Pageable.class))).willReturn(page);

        Page<EventResponse> response = eventFeedService.getEvents(
                0, 1, new EventFilter(CITY_ID, 3L, false));

        assertThat(response.getTotalElements()).isEqualTo(5);
        assertThat(response.getTotalPages()).isEqualTo(5);
        assertThat(response.getContent()).hasSize(1);
        assertThat(response.getContent().get(0).cityId()).isEqualTo(CITY_ID);

        ArgumentCaptor<Specification<Event>> specificationCaptor =
                ArgumentCaptor.forClass(Specification.class);
        verify(eventRepository).findAll(specificationCaptor.capture(), any(Pageable.class));
        assertThat(specificationCaptor.getValue()).isNotNull();
    }

    @Test
    void getEvents_throws400WhenPageIsNegative() {
        assertThatThrownBy(() -> eventFeedService.getEvents(-1, 10, EventFilter.empty()))
                .isInstanceOf(InvalidPaginationException.class)
                .hasMessageContaining("page must be 0 or greater");

        verify(eventRepository, never()).findAll(anySpecification(), any(Pageable.class));
    }

    @Test
    void getEvents_throws400WhenSizeIsBelowOne() {
        assertThatThrownBy(() -> eventFeedService.getEvents(0, 0, EventFilter.empty()))
                .isInstanceOf(InvalidPaginationException.class)
                .hasMessageContaining("size must be between 1 and 100");

        verify(eventRepository, never()).findAll(anySpecification(), any(Pageable.class));
    }

    @Test
    void getEvents_throws400WhenSizeExceedsOneHundred() {
        assertThatThrownBy(() -> eventFeedService.getEvents(0, 101, EventFilter.empty()))
                .isInstanceOf(InvalidPaginationException.class)
                .hasMessageContaining("size must be between 1 and 100");

        verify(eventRepository, never()).findAll(anySpecification(), any(Pageable.class));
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
        given(eventRepository.findAll(anySpecification(), any(Pageable.class)))
                .willReturn(new PageImpl<>(List.of(event), PageRequest.of(0, 10), 1));
        given(mediaUrlBuilder.url("events/42/key", 480))
                .willReturn("/media/events/42/key-480.jpg");
        given(mediaUrlBuilder.url("events/42/key", 960))
                .willReturn("/media/events/42/key-960.jpg");
        given(mediaUrlBuilder.url("events/42/key", 1600))
                .willReturn("/media/events/42/key-1600.jpg");

        EventImageResponse image = eventFeedService.getEvents(0, 10, EventFilter.empty())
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
    void getEventsForVenueProfile_mapsTheVenuePageSortedByEventDate() {
        given(eventRepository.findByVenueProfileId(any(Long.class), any(Pageable.class)))
                .willReturn(new PageImpl<>(List.of(withGenre(event())), PageRequest.of(1, 5), 6));

        Page<EventResponse> response =
                eventFeedService.getEventsForVenueProfile(VENUE_PROFILE_ID, 1, 5);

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
        assertThatThrownBy(() -> eventFeedService.getEventsForVenueProfile(VENUE_PROFILE_ID, 0, 101))
                .isInstanceOf(InvalidPaginationException.class);

        verify(eventRepository, never()).findByVenueProfileId(anyLong(), any(Pageable.class));
    }

    @Test
    void getFilters_returnsGenresCitiesAndDateRangeNormalizedToSast() {
        given(genreService.getGenres()).willReturn(List.of(new GenreResponse(1L, "Amapiano")));
        given(cityService.getCities()).willReturn(List.of(new CityResponse(CITY_ID, "Cape Town")));
        given(eventRepository.findMinEventDate())
                .willReturn(OffsetDateTime.parse("2026-10-01T17:00:00Z"));
        given(eventRepository.findMaxEventDate())
                .willReturn(OffsetDateTime.parse("2026-10-30T17:00:00Z"));

        EventFiltersResponse filters = eventFeedService.getFilters();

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

        EventFiltersResponse filters = eventFeedService.getFilters();

        assertThat(filters.genres()).isEmpty();
        assertThat(filters.cities()).isEmpty();
        assertThat(filters.dateRange()).isNull();
    }

    @Test
    void mapper_mapsTheNoImageSentinelToANullJsonField() {
        given(eventRepository.findAll(anySpecification(), any(Pageable.class)))
                .willReturn(new PageImpl<>(List.of(withGenre(event())), PageRequest.of(0, 10), 1));
        given(venueSummaryProvider.summariesFor(Set.of(VENUE_PROFILE_ID)))
                .willReturn(Map.of(VENUE_PROFILE_ID,
                        new VenueSummary(VENUE_NAME, VenueSummary.NO_IMAGE)));

        EventResponse response = eventFeedService.getEvents(0, 10, EventFilter.empty())
                .getContent().get(0);

        assertThat(response.venueName()).isEqualTo(VENUE_NAME);
        assertThat(response.venueImageUrl()).isNull();
    }
}
