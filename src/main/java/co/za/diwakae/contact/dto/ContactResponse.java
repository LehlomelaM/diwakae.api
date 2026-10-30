package co.za.diwakae.contact.dto;

/**
 * Small acknowledgement for a stored contact submission. It deliberately carries no id and never
 * echoes the stored message.
 */
public record ContactResponse(String message) {
}
