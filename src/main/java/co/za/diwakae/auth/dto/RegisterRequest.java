package co.za.diwakae.auth.dto;

import co.za.diwakae.user.Role;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.nio.charset.StandardCharsets;

public record RegisterRequest(
        @NotBlank @Email @Size(max = 255) String email,
        @NotBlank
        @Size(min = 8, max = 64)
        @Pattern(regexp = "^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d)(?=.*[^A-Za-z\\d]).+$",
                message = "must be 8-64 characters and contain uppercase, lowercase, digit, and special character")
        String password,
        @NotNull Role role,
        @Size(max = 255) String name) {

    /** BCrypt ignores every byte past this point, so a longer password must be rejected. */
    private static final int MAX_PASSWORD_BYTES = 72;

    @AssertTrue(message = "name is required for VENUE accounts")
    public boolean isNameValidForRole() {
        return role != Role.VENUE || (name != null && !name.isBlank());
    }

    /**
     * The character cap does not bound the encoded size: multi-byte characters can push a short
     * password past BCrypt's 72-byte limit, where two different passwords would then authenticate
     * the same account. Useful text only; the byte count is an implementation detail.
     */
    @AssertTrue(message = "must be at most 72 bytes when encoded")
    public boolean isPasswordWithinByteLimit() {
        return password == null
                || password.getBytes(StandardCharsets.UTF_8).length <= MAX_PASSWORD_BYTES;
    }
}
