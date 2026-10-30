package co.za.diwakae.auth.dto;

/**
 * Confirmation body for endpoints whose only outcome is "we accepted the request". It never
 * reveals whether an account exists.
 */
public record MessageResponse(String message) {
}
