package co.za.diwakae.services;

import co.za.diwakae.dto.AuthResponse;
import co.za.diwakae.dto.LoginRequest;
import co.za.diwakae.dto.RegisterRequest;
import org.springframework.stereotype.Service;

@Service
public class AuthService {

    // TODO(subagent): inject UserRepository, PasswordEncoder, JwtService.
    // Steps:
    //   1. register: reject duplicate email -> hash password (BCrypt) ->
    //      persist user with role (VENUE or USER) + createdAt -> return JWT.
    //   2. login: look up by email -> verify password with PasswordEncoder.matches
    //      -> return JWT (or throw on invalid credentials).
    public AuthResponse register(RegisterRequest request) {
        throw new UnsupportedOperationException("Not implemented yet");
    }

    public AuthResponse login(LoginRequest request) {
        throw new UnsupportedOperationException("Not implemented yet");
    }
}