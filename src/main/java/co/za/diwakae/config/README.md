# config/ — subagent tasks

`SecurityConfig.java` (stub exists) — Spring Security setup.

Implement:
- `SecurityFilterChain` that:
  - Disables CSRF (stateless JWT API).
  - Permits `POST /api/auth/**` and `GET /api/events` without authentication.
  - Requires authentication for all other requests, and `ROLE_VENUE` for `POST /api/events`.
  - Configures CORS.
  - Adds a `JwtAuthenticationFilter` (in `security/`) before the username/password filter.
- Expose a `PasswordEncoder` (BCrypt) bean (already defined).
- Optionally configure stateless session management and an `AuthenticationEntryPoint` for 401 responses.

Note: this is Spring Security 7 (comes with Spring Boot 4). Use the lambda DSL (`http.csrf(csrf -> csrf.disable())`, `http.authorizeHttpRequests(auth -> ...)`).