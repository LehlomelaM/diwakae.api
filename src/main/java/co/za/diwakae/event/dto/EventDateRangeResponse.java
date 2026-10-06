package co.za.diwakae.event.dto;

import java.time.OffsetDateTime;

/**
 * Earliest and latest event dates currently present, normalized to SAST. {@code null} when there
 * are no events to derive a range from.
 */
public record EventDateRangeResponse(OffsetDateTime from, OffsetDateTime to) {
}
