package co.za.diwakae.contact.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * A public contact-form submission.
 *
 * <p>{@code category} is a {@code String}, not the enum, on purpose: a bad enum constant inside the
 * JSON body is rejected by Jackson as a malformed body before Bean Validation runs, which loses the
 * per-field message. The service parses this value and answers {@code 400} with a field-specific
 * message when it is unknown.</p>
 */
public record ContactRequest(
        @NotBlank @Size(max = 32) String category,
        @NotBlank @Size(max = 255) String name,
        @NotBlank @Email @Size(max = 255) String email,
        @NotBlank @Size(max = 5000) String message) {
}
