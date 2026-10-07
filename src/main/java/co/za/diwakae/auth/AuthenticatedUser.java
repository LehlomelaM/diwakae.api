package co.za.diwakae.auth;

import co.za.diwakae.user.Role;

public record AuthenticatedUser(Long id, String email, Role role) {
}
