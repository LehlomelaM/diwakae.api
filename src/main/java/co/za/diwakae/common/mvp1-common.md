# MVP1 — Common / Cross-cutting (diwakae-common)

**Audience:** the `diwakae-common` subagent. **Read this before changing the shared error contract
or cross-cutting exception handling** (`ErrorResponse`, `GlobalExceptionHandler`).

This is the authoritative MVP1 requirement set for the cross-cutting/common domain, derived from
the project spec. Every item cites its source; nothing here is a new requirement. The checklist
below is what must hold for MVP1 — verify it, don't just skim it. Suggestions that are *not* spec
requirements live separately in `suggestion.md` (project root).

Sources: `mvp1-specification.md`, `docs/API.md`, `docs/TECHNOLOGIES.md`.

## Error contract

- [ ] Errors are returned with the appropriate HTTP status (JSON body where applicable)
      (`docs/API.md:11`).
- [ ] `400` — validation error (`docs/API.md:39`).
- [ ] `409` — email already registered (`docs/API.md:38`).
- [ ] `401` — invalid credentials (`docs/API.md:65`); missing/invalid token (`docs/API.md:94`).
- [ ] `403` — not a `VENUE` (`docs/API.md:95`).

## Conventions

- [ ] Content type is `application/json` (`docs/API.md:7`).
- [ ] Authentication is JWT sent as `Authorization: Bearer <token>` (`docs/API.md:8`).
- [ ] Roles are `VENUE` and `USER` (`docs/API.md:9`).

## Shapes

- [ ] `dto/` records define request/response shapes; `models/` are the DB entities
      (`docs/API.md:128`).

## Stack (from `docs/TECHNOLOGIES.md`)

- [ ] Java 21 LTS (`docs/TECHNOLOGIES.md:9`).
- [ ] Spring Boot 4.1.1 with Web, Data JPA, Security, Validation starters
      (`docs/TECHNOLOGIES.md:10`).
- [ ] Gradle run via the wrapper (`./gradlew`) (`docs/TECHNOLOGIES.md:11`).
- [ ] H2 for development; PostgreSQL is the production target (`docs/TECHNOLOGIES.md:13,26-43`).
- [ ] Lombok for boilerplate reduction (`docs/TECHNOLOGIES.md:16`).