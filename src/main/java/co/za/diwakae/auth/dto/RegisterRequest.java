package co.za.diwakae.auth.dto;

import co.za.diwakae.user.Role;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record RegisterRequest(
        @NotBlank @Email @Size(max = 255) String email,
        @NotBlank
        @Size(min = 8, max = 64)
        @Pattern(regexp = "^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d)(?=.*[^A-Za-z\\d]).+$",
                message = "must be 8-64 characters and contain uppercase, lowercase, digit, and special character")
        String password,
        @NotNull Role role,
        @Size(max = 255) String name) {

    @AssertTrue(message = "name is required for VENUE accounts")
    public boolean isNameValidForRole() {
        return role != Role.VENUE || (name != null && !name.isBlank());
    }
}
