# security/ — subagent tasks

`JwtService.java` (stub exists) — JWT handling via `io.jsonwebtoken` (jjwt 0.12).

Implement:
- `generateToken(User)` — build a signed JWT with claims (e.g. `sub` = email, `role`), a secret from configuration, and an expiry.
- Token validation + extraction (`validateToken`, or methods to read subject/role).
- A `JwtAuthenticationFilter` (`OncePerRequestFilter`) that reads the `Authorization: Bearer <token>` header, validates, and sets the `SecurityContext` (authorities from `role`).

Notes:
- Externalize the secret and expiry in `application.properties` (e.g. `app.jwt.secret`, `app.jwt.expiration-ms`) and inject via `@Value`.
- Register the filter in `config/SecurityConfig`.