package co.za.diwakae.dto;

import co.za.diwakae.enums.Role;

public record RegisterRequest(String email, String password, Role role) {
}