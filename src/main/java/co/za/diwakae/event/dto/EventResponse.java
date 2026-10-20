package co.za.diwakae.event.dto;

import java.time.OffsetDateTime;
import java.util.List;

public record EventResponse(
        Long id,
        String title,
        String description,
        OffsetDateTime eventDate,
        Long cityId,
        String cityName,
        Long venueId,
        String venueEmail,
        String venueName,
        List<EventGenreResponse> genres,
        EventGenreResponse mainGenre,
        List<EventImageResponse> images) {
}
