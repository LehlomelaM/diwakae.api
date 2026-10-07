package co.za.diwakae.auth;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum JwtClaim {
    ROLE("role"),
    UID("uid");

    private final String key;
}