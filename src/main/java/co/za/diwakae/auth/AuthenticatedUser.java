package co.za.diwakae.auth;

import co.za.diwakae.user.Role;

import java.util.Objects;

/** The authenticated principal placed in the security context by the filter. */
public record AuthenticatedUser(Long id, String email, Role role) {

    public AuthenticatedUser {
        Objects.requireNonNull(id, "id");
        Objects.requireNonNull(email, "email");
        Objects.requireNonNull(role, "role");
    }
}
