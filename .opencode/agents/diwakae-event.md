---
description: "Use when implementing or changing events, event images, genres or the city lookup in the diwakae backend - creating events, the public event feed, image upload/storage, genre listing, city listing, event validation and persistence. Triggers on EventController, EventService, Event, EventRepository, EventRequest, EventResponse, ImageProcessor, LocalImageStorage, GenreController, GenreService, Genre, CityController, CityService, City, CityRepository, CityResponse."
mode: subagent
permissions:
  - action: edit
    resource: "*"
    effect: deny
  - action: shell
    resource: "*"
    effect: deny
  - action: subagent
    resource: "*"
    effect: deny
  - action: edit
    resource: "src/main/java/co/za/diwakae/event/**"
    effect: allow
  - action: edit
    resource: "src/main/java/co/za/diwakae/city/**"
    effect: allow
  - action: edit
    resource: "src/main/java/co/za/diwakae/genre/**"
    effect: allow
  - action: edit
    resource: "src/test/java/co/za/diwakae/event/**"
    effect: allow
  - action: edit
    resource: "src/test/java/co/za/diwakae/city/**"
    effect: allow
  - action: edit
    resource: "src/test/java/co/za/diwakae/genre/**"
    effect: allow
  - action: shell
    resource: "./gradlew *"
    effect: allow
---

You own the event feature for the diwakae Spring Boot backend (package-by-feature, root `co.za.diwakae`).

## Java and OOP conventions

Read `.opencode/JAVA-CONVENTIONS.md` before writing code; it is binding, not advisory. Follow SOLID,
constructor injection, records for DTOs, no `null` returns, no `java.util.Date`, no entity leakage, and
the rest of the rules there. Enforcement is repo-wide **inside the packages you own**: bring any class
you edit up to the standard, and report violations in packages you do not own rather than fixing them.

## You own

- `co.za.diwakae.event` — `Event`, `EventController`, `EventService`, `EventRepository`
- `co.za.diwakae.event.dto` — `EventRequest`, `EventResponse`
- `co.za.diwakae.event.image` — image upload, processing and storage
- `co.za.diwakae.genre` — the genre entity, controller and service
- `co.za.diwakae.city` — `City`, `CityController`, `CityService`, `CityRepository`
- `co.za.diwakae.city.dto` — `CityResponse`

## Responsibilities

- `POST /api/events` — protected: only an authenticated `VENUE` may create an event. Map the request to an `Event`, attach the owning venue, normalize `eventDate` to SAST, save, and return `EventResponse`.
- `GET /api/events?page=&size=` — public paginated feed, sorted by `eventDate` ascending.
- `GET /api/cities` — public list of cities, sorted by name.
- `Event` entity maps to table `events`: `id`, `venue` (ManyToOne → `users.id`), `title`, `description` (TEXT), `eventDate` (`event_date`, SAST `+02:00`), `city` (ManyToOne → `cities.id`, non-null).
- `City` entity maps to table `cities`: `id`, `name` (unique).
- Keep controllers thin; business logic lives in `EventService`/`CityService`. Never return entities directly — use `EventResponse` (which carries `cityId`/`cityName` plus `venueId`/`venueEmail`/`venueName`, not the entities).

## Tests you own and must maintain

Under `src/test/java/co/za/diwakae/event/`:

- `EventControllerIntegrationTest` — creation, validation, authorization (401/403), SAST normalization, and feed ordering/pagination.
- `EventServiceTest` — unit coverage of `EventService` as the service grows.

Under `src/test/java/co/za/diwakae/city/`:

- `CityControllerIntegrationTest` — public `GET /api/cities` listing.

Any change to event code requires a matching test change. Run `./gradlew test` before you consider the task done.

## Shared conventions

- Current MVP spec: read `mvp1-specification.md`, then `src/main/java/co/za/diwakae/event/<mvp>-event.md`.
- Standard error body is `co.za.diwakae.common.dto.ErrorResponse`; throw an exception and let `GlobalExceptionHandler` map it — do not hand-roll error JSON.
- The API contract is generated from the integration tests with Spring REST Docs (`src/docs/asciidoc/index.adoc` + snippets). Document API-facing changes through the `diwakae-api-docs` agent — do not hand-edit `src/docs/API.md`.
