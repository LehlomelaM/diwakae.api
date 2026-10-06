package co.za.diwakae.event.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.OffsetDateTime;
import java.util.List;

public record EventRequest(
        @NotBlank String title,
        String description,
        @NotNull OffsetDateTime eventDate,
        @NotNull Long cityId,
        @Size(max = 3, message = "must contain at most 3 genre ids")
        List<Long> genreIds) {
}
