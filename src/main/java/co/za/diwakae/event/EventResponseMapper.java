package co.za.diwakae.event;

import co.za.diwakae.city.City;
import co.za.diwakae.event.dto.EventGenreResponse;
import co.za.diwakae.event.dto.EventImageResponse;
import co.za.diwakae.event.dto.EventResponse;
import co.za.diwakae.event.dto.ImageVariantResponse;
import co.za.diwakae.event.image.ImageVariantPolicy;
import co.za.diwakae.event.image.MediaUrlBuilder;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Component;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Maps an {@link Event} aggregate to the public {@link EventResponse} shape.
 *
 * <p>Venue summaries are looked up once per page, never once per event. Without a venue provider
 * every event still maps, with no venue name or image. The empty-string {@link VenueSummary#NO_IMAGE}
 * becomes a JSON {@code null} on {@code EventResponse.venueImageUrl}, preserving the published
 * response contract.</p>
 */
@Component
public class EventResponseMapper {

    private static final ZoneOffset SAST = ZoneOffset.ofHours(2);

    private final Optional<VenueSummaryProvider> venueSummaryProvider;
    private final MediaUrlBuilder mediaUrlBuilder;

    public EventResponseMapper(Optional<VenueSummaryProvider> venueSummaryProvider,
                               MediaUrlBuilder mediaUrlBuilder) {
        this.venueSummaryProvider = Objects.requireNonNull(
                venueSummaryProvider, "venueSummaryProvider");
        this.mediaUrlBuilder = Objects.requireNonNull(mediaUrlBuilder, "mediaUrlBuilder");
    }

    public EventResponse toResponse(Event event) {
        return toResponse(event, venueSummaries(List.of(event)));
    }

    public Page<EventResponse> toPage(Page<Event> events) {
        Map<Long, VenueSummary> summaries = venueSummaries(events.getContent());
        return events.map(event -> toResponse(event, summaries));
    }

    public EventImageResponse toImageResponse(EventImage image) {
        List<ImageVariantResponse> variants = ImageVariantPolicy
                .specs(image.getWidth(), image.getHeight())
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

    private EventResponse toResponse(Event event, Map<Long, VenueSummary> summaries) {
        City city = event.getCity();
        VenueSummary summary = event.getVenueProfileId() == null
                ? null
                : summaries.get(event.getVenueProfileId());
        List<EventGenreResponse> genres = genres(event);

        return new EventResponse(
                event.getId(),
                event.getTitle(),
                event.getDescription(),
                toSast(event.getEventDate()),
                city.getId(),
                city.getName(),
                event.getVenueProfileId(),
                summary == null ? null : summary.name(),
                summary == null ? null : imageUrlOrNull(summary.imageUrl()),
                genres,
                mainGenre(genres),
                images(event));
    }

    private static List<EventGenreResponse> genres(Event event) {
        return event.getGenres().stream()
                .sorted(Comparator.comparingInt(EventGenre::getPosition))
                .map(link -> new EventGenreResponse(
                        link.getGenre().getId(),
                        link.getGenre().getName(),
                        link.getPosition()))
                .toList();
    }

    /**
     * The position-1 genre, which every event created through this service has. A row without
     * genres cannot honour the response contract, so it fails loudly instead of returning a null the
     * client would have to special-case.
     */
    private static EventGenreResponse mainGenre(List<EventGenreResponse> genres) {
        return genres.stream()
                .filter(genre -> genre.position() == 1)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException(
                        "Event data is inconsistent: an event without genres cannot be mapped"));
    }

    private List<EventImageResponse> images(Event event) {
        return event.getImages().stream()
                .sorted(Comparator.comparingInt(EventImage::getPosition))
                .map(this::toImageResponse)
                .toList();
    }

    /** One profile lookup per page, never per event. */
    private Map<Long, VenueSummary> venueSummaries(List<Event> events) {
        if (events.isEmpty()) {
            return Map.of();
        }
        Set<Long> venueProfileIds = events.stream()
                .map(Event::getVenueProfileId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (venueProfileIds.isEmpty()) {
            return Map.of();
        }
        return venueSummaryProvider
                .map(provider -> Objects.requireNonNull(
                        provider.summariesFor(venueProfileIds),
                        "VenueSummaryProvider returned no map"))
                .orElseGet(() -> Map.of());
    }

    private static String imageUrlOrNull(String imageUrl) {
        return imageUrl.isEmpty() ? null : imageUrl;
    }

    private static OffsetDateTime toSast(OffsetDateTime dateTime) {
        return dateTime.withOffsetSameInstant(SAST);
    }
}
