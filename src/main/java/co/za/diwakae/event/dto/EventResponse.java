package co.za.diwakae.event.dto;

import java.time.OffsetDateTime;

public record EventResponse(
        Long id,
        String title,
        String description,
        OffsetDateTime eventDate,
        String location,
        Long venueId,
        String venueEmail) {
}