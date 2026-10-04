# MVP1 — Common / Cross-cutting (diwakae-common)

**Audience:** the `diwakae-common` subagent. **Read this before changing the shared error contract
or cross-cutting exception handling** (`ErrorResponse`, `GlobalExceptionHandler`).

This is the authoritative MVP1 requirement set for the cross-cutting/common domain, derived from
the project spec. Every item cites its source; nothing here is a new requirement. The checklist
below is what must hold for MVP1 — verify it, don't just skim it. Suggestions that are *not* spec
requirements live separately in `suggestion.md` (project root).

Sources: `mvp1-specification.md`, `src/docs/API.md`, `src/docs/TECHNOLOGIES.md`.

## Error contract

- [ ] Errors are returned with the appropriate HTTP status (JSON body where applicable)
      (`src/docs/API.md`).
- [ ] `400` — validation error (`src/docs/API.md`).
- [ ] `409` — email already registered (`src/docs/API.md`).
- [ ] `401` — invalid credentials (`src/docs/API.md`).
- [ ] `403` — not a `VENUE` (`src/docs/API.md`).

## Conventions

- [ ] Content type is `application/json` (`src/docs/API.md`).
- [ ] Authentication is JWT sent as `Authorization: Bearer <token>` (`src/docs/API.md`).
- [ ] Roles are `VENUE` and `USER` (`src/docs/API.md`).

## Shapes

- [ ] `dto/` records define request/response shapes; `models/` are the DB entities
      (`src/docs/API.md`).

## Stack (from `src/docs/TECHNOLOGIES.md`)

- [ ] Java 21 LTS (`src/docs/TECHNOLOGIES.md`).
- [ ] Spring Boot 4.1.1 with Web, Data JPA, Security, Validation starters
      (`src/docs/TECHNOLOGIES.md`).
- [ ] Gradle run via the wrapper (`./gradlew`) (`src/docs/TECHNOLOGIES.md`).
- [ ] H2 for development; PostgreSQL is the production target (`src/docs/TECHNOLOGIES.md`).
- [ ] Lombok for boilerplate reduction (`src/docs/TECHNOLOGIES.md`).
