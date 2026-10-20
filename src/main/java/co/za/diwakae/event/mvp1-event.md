# MVP1 — Event (diwakae-event)

**Audience:** the `diwakae-event` subagent. **Read this before changing event creation, the public
feed, event validation, or persistence** (`Event`, `EventController`, `EventService`,
`EventRepository`, the event DTOs).

This is the authoritative MVP1 requirement set for the event domain, derived from the project spec.
Every item cites its source; nothing here is a new requirement. The checklist below is what must
hold for MVP1 — verify it, don't just skim it. Suggestions that are *not* spec requirements live
separately in `suggestion.md` (project root).

> **Note:** The City model **is the current MVP1 model**: `events.city_id` references `cities.id`, and
> create-event carries `cityId`. `mvp1-specification.md` has been updated to match, so this document
> and the project spec are now consistent on cities.

Sources: `mvp1-specification.md`, `src/docs/API.md`.

## Scope

- `controllers/EventController.java` — event API endpoints (`mvp1-specification.md:51`).
- `models/Event.java` — event database blueprint (`mvp1-specification.md:54`).
- `repositories/EventRepository.java` — database interaction (`mvp1-specification.md:57`).
- `services/EventService.java` — event business logic (`mvp1-specification.md:60`).
- `image/` — event-image processing, variant storage and `/media/**` serving.

## `cities` table

(`src/docs/API.md` — replaces the earlier `location` requirement in `mvp1-specification.md:34`)

- [ ] `id` — primary key (identity).
- [ ] `name` — string, unique.
- [ ] The cities loaded on startup are `Cape Town`, `Johannesburg`, `Durban`, `Pretoria`.

## `events` table

(`mvp1-specification.md:29-34`)

- [ ] `id` — primary key.
- [ ] `venue_id` — foreign key pointing to `users.id`.
- [ ] `title` — string.
- [ ] `description` — text.
- [ ] `event_date` — timestamp in UTC.
- [ ] `city_id` — foreign key pointing to `cities.id`; replaces the earlier `location` requirement
      (`src/docs/API.md`).

## `event_images` table

(`mvp1-specification.md` — venue-owned event images)

- [ ] `id` — primary key (identity).
- [ ] `event_id` — foreign key pointing to `events.id`, `ON DELETE CASCADE`.
- [ ] `object_key` — extension-less base key of the stored variants (`events/{eventId}/{uuid}`).
- [ ] `position` — `SMALLINT`, 1..3, unique per event.
- [ ] `width`, `height` — dimensions of the uploaded source image after EXIF orientation is applied.
- [ ] `created_at` — timestamp.
- [ ] An event has at most **3** images; a fourth upload for the owning venue returns `400`.
      Authorization is checked first, so a `USER` gets `403` and an anonymous request gets `401`
      before capacity is considered.

## Create event

`POST /api/events` — a protected route: only a logged-in `VENUE` can create an event
(`mvp1-specification.md:67`). Venue actions: create an event (Title, description, date, city)
(`src/docs/API.md`; replaces the earlier `location` requirement in `mvp1-specification.md:11`).

- [ ] Request body: `title`, `description`, `eventDate`, `cityId`, `genreIds` (`src/docs/API.md`).
- [ ] `genreIds` is required: every event must have **at least one genre** and at most **3**.
      Omitting the field, sending an empty list, or sending more than 3 ids returns `400`. Duplicate
      and unknown ids also return `400`.
- [ ] `cityId` must reference an existing city; an unknown id returns `400` (`src/docs/API.md`).
- [ ] Success returns `200` with the created event (`src/docs/API.md`).
- [ ] Missing/invalid token returns `401` (`src/docs/API.md`).
- [ ] Not a `VENUE` returns `403` (`src/docs/API.md`).

## Event images

`POST /api/events/{eventId}/images` (multipart part `file`) and
`DELETE /api/events/{eventId}/images/{imageId}` (`mvp1-specification.md` — venue actions).

- [ ] Images are venue-owned: only the authenticated `VENUE` that owns the event may upload or
      delete. A different venue gets `403`; an unknown event gets `404`.
- [ ] Uploads accept `image/jpeg` or `image/png` only. The declared type is an allow-list check
      (`415` otherwise) and the bytes are decoded as well; corrupt/undecodable images and images
      over 40 megapixels return `400`, and files over 10MB return `413`.
- [ ] The server applies EXIF orientation, flattens PNG transparency onto white, downscales with
      high-quality interpolation and re-encodes progressive JPEG at quality ~0.8, stripping all
      metadata.
- [ ] Variant widths are 480 (`card`), 960 (`medium`) and 1600 (`large`). A target wider than the
      source is skipped (never upscaled); a source narrower than 480 emits one `card` variant at
      the source width. Every variant reports its actual width/height.
- [ ] The first free position 1..3 is assigned (gaps left by deletes are reused). A pessimistic
      write lock on the event row serializes concurrent uploads so the re-check and insert cannot
      race; the unique `(event_id, position)` constraint remains the final database guard.
- [ ] Deleting an image removes its row and every variant file. A venue replaces an image by
      deleting it and uploading a new one; every upload is re-encoded from scratch.
- [ ] Files are written atomically under `app.media.root` with UUID names only; the DB stores just
      the base key.
- [ ] URLs are relative: `${app.media.public-base-url}/${objectKey}-${width}.jpg`
      (default `/media/...`). `GET /media/**` serves the local root in dev with a one-year
      immutable cache header; nginx serves it in production.

## Genres

- [ ] Every event carries 1-3 genres; `position 1` is the main genre by display convention, and the
      response repeats it as `mainGenre` (never `null` for newly created events).
- [ ] The union of all genres can be discovered via `GET /api/genres` and in `GET /api/events/filters`.
- [ ] The dev seed (`import.sql`) includes an `Other` genre row as a catch-all option.

## Public feed

`GET /api/events` — public; returns a list of all upcoming events (`mvp1-specification.md:11,68`).

- [ ] Query params: `page` (default `0`), `size` (default `10`) (`src/docs/API.md`).
- [ ] Success returns `200` with a Spring `Page` of event objects (`src/docs/API.md`).
- [ ] Pagination: with `N` total events and `size = k`, the number of pages is `P = ceil(N / k)`
      (`mvp1-specification.md:88-98`, `src/docs/API.md`).

## Response fields

- [ ] Each event carries `id`, `title`, `description`, `eventDate`, `cityId`, `cityName`, `venueId`,
      `venueEmail`, `venueName` (`src/docs/API.md`). `venueName` is the venue's registered `name`.
- [ ] Each event carries `images` (empty list when none): `id`, `position`, oriented source
      `width`/`height` and `variants` (`size`, `url`, `width`, `height`). Variant URLs are relative
      to the API host.

## Timestamps

- [ ] Timestamps are ISO 8601 with the SAST offset `+02:00`, e.g.
      `"2026-10-01T19:00:00+02:00"` (`src/docs/API.md`).
- [ ] `event_date` is stored in UTC (`mvp1-specification.md:33`).

## DTOs

- [ ] `dto/` records define request/response shapes; `models/` are the DB entities
      (`src/docs/API.md`).
