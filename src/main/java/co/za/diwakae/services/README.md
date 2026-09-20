# services/ — subagent tasks

Business logic (stubs exist — replace `UnsupportedOperationException` with real code).

- `AuthService.java`
  - `register`: validate role (`VENUE`/`USER`); reject duplicate email; encode password with `PasswordEncoder`; set `createdAt`; save; return `JwtService.generateToken`.
  - `login`: find by email; `passwordEncoder.matches(...)`; return token or throw on invalid credentials.
- `EventService.java`
  - `createEvent`: resolve authenticated VENUE; map `EventRequest` → `Event`; save.
  - `getEvents`: `EventRepository.findAll(PageRequest.of(page, size, Sort.by("eventDate").ascending()))`.

Dependencies to inject: `AuthService` → `UserRepository`, `PasswordEncoder`, `JwtService`; `EventService` → `EventRepository` (+ `UserRepository` if it resolves the venue). Use constructor injection.

Use `dto/` records for inputs/outputs; don't expose entities in API responses.

## EventService — suggested improvements (todo)

1. **N+1 query in `getEvents`** — `toResponse` accesses the LAZY `venue`, issuing one query per event. Fetch the venue eagerly via `@EntityGraph(attributePaths = "venue")` or a JPQL `join fetch` in a custom `EventRepository.findAll` query.
2. **Fragile principal lookup** — `currentVenue()` assumes `authentication.getName()` is the email. Prefer resolving the user by id from the principal, or a `@CurrentUser`/`@AuthenticationPrincipal` helper.
3. **Hardcoded sort string** — `Sort.by("eventDate")` breaks at runtime on a typo. Use the JPA metamodel (`Event_.eventDate`) or a constant.
4. **SAST normalization** — `ZoneOffset.ofHours(2)` is a fixed offset, not the `Africa/Johannesburg` zone. Prefer `ZoneId.of("Africa/Johannesburg")` for wall-clock correctness.
5. **Duplicate auth checks** — the `authentication == null / !isAuthenticated()` guard often duplicates controller/security-layer checks. Centralize in a shared security util.
6. **Magic error strings** — extract to constants or a message bundle.
7. **Duplicate-event guard** — confirm whether the same venue creating identical events should be rejected.
8. **Consider MapStruct** — replace the manual `toResponse` mapping with a compile-time mapper (centralize the SAST conversion via `@Named`/`@Context`). Trivial for the current flat 7-field DTO; pays off as more DTOs are added. MapStruct does not fix the N+1 issue (that is repository-layer fetching).
9. batch job that runs to delete old events