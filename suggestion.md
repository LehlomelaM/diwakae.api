# Suggestions

The items below are **not** from the MVP1 specification. They are review findings and improvement
ideas found by comparing the spec against the current code. Treat them as suggestions, not
requirements. Each notes where it was observed.

## Security (`src/main/java/co/za/diwakae/config/mvp1-security.md`)

- **CORS is documented but not implemented.** The spec assigns CORS to the config/ security
  configuration (`mvp1-specification.md:47`), but `SecurityConfig` has no CORS setup. It currently
  works only because the frontend uses a Vite proxy (`src/docs/API.md`).
- **JWT secret is a committed placeholder.** `application.properties:18` contains
  `change-me-32-bytes-minimum-secret-key-here`. Prefer injecting the real secret via env var /
  secrets manager and document rotation.
- **H2 console is enabled.** `application.properties:10` sets `spring.h2.console.enabled=true`;
  ensure this is off outside development.
- **Postgres profiling — resolved.** The `prod` profile is wired up (`application-prod.properties`,
  Flyway-managed schema) and dev keeps H2; see `src/docs/TECHNOLOGIES.md:62-82`.
- **Security headers** (HSTS, X-Content-Type-Options, frame options) are not set explicitly.
- **No rate limiting / brute-force protection** on login or register.
- **Auth-failure logging** without tokens/secrets is not present.

## Authentication (`src/main/java/co/za/diwakae/auth/mvp1-auth.md`)

- **Typed principal.** `JwtService` puts the email in `sub`; downstream code re-queries the user by
  email. Consider carrying the user id in the token and resolving a typed principal
  (`@AuthenticationPrincipal`). See `diwakae-auth.md:32`, `diwakae-event.md:32`.
- **Token lifetime/rotation** is configurable (`app.jwt.expiration-ms`) but not documented for
  operators.

## Event (`src/main/java/co/za/diwakae/event/mvp1-event.md`)

- **Pagination size is unbounded.** `GET /api/events` accepts any `size`; consider clamping to a
  maximum (`EventController.java:28`).
- **"Upcoming" filter is missing.** The spec says the feed shows *upcoming* events
  (`mvp1-specification.md:11`), but `EventService.getEvents` returns all events via `findAll`
  (`EventService.java:48-51`).
- **Fragile principal lookup.** `EventService.currentVenue()` reads `SecurityContextHolder` and
  assumes `getName()` is the email (`EventService.java:53-60`); resolve it at the controller.
- **Duplicate auth check.** The `isAuthenticated()` guard in the service duplicates the security
  layer (`EventService.java:55`); consider centralizing.

## Common (`src/main/java/co/za/diwakae/common/mvp1-common.md`)

- **No generic 500 handler.** `GlobalExceptionHandler` maps several exceptions but has no catch-all,
  so unhandled exceptions fall through to Spring's default body, which may leak internals
  (`GlobalExceptionHandler.java:16-41`).
- **Exception `reason` is passed through** for `ResponseStatusException`
  (`GlobalExceptionHandler.java:40`); make sure reasons never contain internals.

## Tests

- **`GlobalExceptionHandlerTest`** — no coverage of the error mapping (`diwakae-common.md:28`).