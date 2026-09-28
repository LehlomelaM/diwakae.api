# MVP1 — Event (diwakae-event)

**Audience:** the `diwakae-event` subagent. **Read this before changing event creation, the public
feed, event validation, or persistence** (`Event`, `EventController`, `EventService`,
`EventRepository`, the event DTOs).

This is the authoritative MVP1 requirement set for the event domain, derived from the project spec.
Every item cites its source; nothing here is a new requirement. The checklist below is what must
hold for MVP1 — verify it, don't just skim it. Suggestions that are *not* spec requirements live
separately in `suggestion.md` (project root).

Sources: `mvp1-specification.md`, `docs/API.md`.

## Scope

- `controllers/EventController.java` — event API endpoints (`mvp1-specification.md:51`).
- `models/Event.java` — event database blueprint (`mvp1-specification.md:54`).
- `repositories/EventRepository.java` — database interaction (`mvp1-specification.md:57`).
- `services/EventService.java` — event business logic (`mvp1-specification.md:60`).

## `events` table

(`mvp1-specification.md:29-34`)

- [ ] `id` — primary key.
- [ ] `venue_id` — foreign key pointing to `users.id`.
- [ ] `title` — string.
- [ ] `description` — text.
- [ ] `event_date` — timestamp in UTC.
- [ ] `location` — string.

## Create event

`POST /api/events` — a protected route: only a logged-in `VENUE` can create an event
(`mvp1-specification.md:67`). Venue actions: create an event (Title, description, date, location)
(`mvp1-specification.md:11`).

- [ ] Request body: `title`, `description`, `eventDate`, `location` (`docs/API.md:82-86`).
- [ ] Success returns `200` with the created event (`docs/API.md:93`).
- [ ] Missing/invalid token returns `401` (`docs/API.md:94`).
- [ ] Not a `VENUE` returns `403` (`docs/API.md:95`).

## Public feed

`GET /api/events` — public; returns a list of all upcoming events (`mvp1-specification.md:11,68`).

- [ ] Query params: `page` (default `0`), `size` (default `10`) (`docs/API.md:107-112`).
- [ ] Success returns `200` with a Spring `Page` of event objects (`docs/API.md:118`).
- [ ] Pagination: with `N` total events and `size = k`, the number of pages is `P = ceil(N / k)`
      (`mvp1-specification.md:88-98`, `docs/API.md:120`).

## Response fields

- [ ] Each event carries `id`, `title`, `description`, `eventDate`, `location`, `venueId`,
      `venueEmail` (`docs/API.md:93,118`).

## Timestamps

- [ ] Timestamps are ISO 8601 with the SAST offset `+02:00`, e.g.
      `"2026-10-01T19:00:00+02:00"` (`docs/API.md:10`).
- [ ] `event_date` is stored in UTC (`mvp1-specification.md:33`).

## DTOs

- [ ] `dto/` records define request/response shapes; `models/` are the DB entities
      (`docs/API.md:128`).