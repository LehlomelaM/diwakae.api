package co.za.diwakae.auth.dto;

import java.util.Objects;

/**
 * Confirmation body for endpoints whose only outcome is "we accepted the request". It never
 * reveals whether an account exists.
 */
public record MessageResponse(String message) {

    public MessageResponse {
        Objects.requireNonNull(message, "message");
    }
}
