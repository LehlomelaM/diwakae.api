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