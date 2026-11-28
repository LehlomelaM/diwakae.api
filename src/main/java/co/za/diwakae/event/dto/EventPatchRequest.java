package co.za.diwakae.event.dto;

import jakarta.validation.constraints.Size;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * Partial update of an event. Every field is optional: an absent (JSON {@code null}) field means
 * "leave this value unchanged", so a venue can rename an event without resending the date, and an
 * edit form that sends everything still works.
 *
 * <p>Fields that are present are validated exactly like creation: the date must be in the future, the
 * city must exist, and the genre list must hold 1 to 3 distinct known ids. The description is capped
 * at 5000 characters, the same cap as the contact message. There is no way to clear the description
 * through this record; send an empty string to blank it.</p>
 */
public record EventPatchRequest(
        @Size(max = 255) String title,
        @Size(max = 5000, message = "must be at most 5000 characters") String description,
        OffsetDateTime eventDate,
        Long cityId,
        @Size(max = 3, message = "must contain at most 3 genre ids") List<Long> genreIds) {
}
