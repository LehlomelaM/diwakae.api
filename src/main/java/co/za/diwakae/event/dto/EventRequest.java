package co.za.diwakae.event.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.OffsetDateTime;
import java.util.List;

public record EventRequest(
        @NotBlank @Size(max = 255) String title,
        String description,
        @NotNull OffsetDateTime eventDate,
        @NotNull Long cityId,
        @NotNull Long venueId,
        @NotEmpty(message = "must contain at least 1 genre id")
        @Size(max = 3, message = "must contain at most 3 genre ids")
        List<Long> genreIds) {
}
