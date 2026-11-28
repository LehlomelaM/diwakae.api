package co.za.diwakae.auth.dto;

import java.util.Objects;

/** The signed JWT returned after login or email verification. */
public record AuthResponse(String token) {

    public AuthResponse {
        Objects.requireNonNull(token, "token");
    }
}
