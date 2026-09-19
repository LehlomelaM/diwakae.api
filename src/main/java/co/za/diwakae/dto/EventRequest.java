package co.za.diwakae.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

import java.time.Instant;

public record EventRequest(
        @NotBlank String title,
        String description,
        @NotNull Instant eventDate,
        @NotBlank String location) {
}