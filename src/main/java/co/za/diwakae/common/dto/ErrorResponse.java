package co.za.diwakae.common.dto;

import java.time.Instant;
import java.util.Objects;

/**
 * The single error body every failing endpoint returns.
 *
 * <p>The field names and their order are part of the published API contract: {@code timestamp},
 * {@code status}, {@code error}, {@code message}. Clients and the generated REST Docs snippets
 * depend on them, so they are never renamed, reordered or removed — new fields go through the
 * API docs agent.</p>
 *
 * <p>Nulls are rejected at construction, not allowed to travel to the serializer as
 * {@code null} fields.</p>
 */
public record ErrorResponse(Instant timestamp, int status, String error, String message) {

    public ErrorResponse {
        Objects.requireNonNull(timestamp, "timestamp");
        Objects.requireNonNull(error, "error");
        Objects.requireNonNull(message, "message");
    }
}
