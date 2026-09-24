package co.za.diwakae.event.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.OffsetDateTime;

public record EventRequest(
        @NotBlank String title,
        String description,
        @NotNull OffsetDateTime eventDate,
        @NotBlank String location) {
}