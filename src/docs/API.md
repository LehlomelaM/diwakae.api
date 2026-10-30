# Diwakae API

The API contract is generated from the integration tests using Spring REST Docs, so it cannot
drift from the implementation: if a request/response shape or status code changes without the
documentation being updated, the test suite fails.

- Source (hand-written narrative + includes): [`src/docs/asciidoc/index.adoc`](asciidoc/index.adoc)
- Generated snippets (produced by `./gradlew test`): `build/generated-snippets/`
- Rendered document: run `./gradlew asciidoctor` and open `build/docs/asciidoc/index.html`

The endpoint summaries below are a quick index only. The rendered document is the source of truth.

| Method | Path | Access | Documented by |
|---|---|---|---|
| `POST` | `/api/auth/register` | Public; `201` message only, account starts unverified | `AuthControllerIntegrationTest` |
| `POST` | `/api/auth/verify` | Public; exchanges a verification token for a JWT | `AuthControllerIntegrationTest` |
| `POST` | `/api/auth/resend` | Public; always `202`, never reveals account existence | `AuthControllerIntegrationTest` |
| `POST` | `/api/auth/login` | Public; `403` body when the email is unverified | `AuthControllerIntegrationTest` |
| `GET` | `/api/cities` | Public | `CityControllerIntegrationTest` |
| `GET` | `/api/genres` | Public | `GenreControllerIntegrationTest` |
| `POST` | `/api/events` | `VENUE` role | `EventControllerIntegrationTest` |
| `GET` | `/api/events/{eventId}` | Public | `EventControllerIntegrationTest` |
| `PATCH` | `/api/events/{eventId}` | `VENUE` role; owning venue only | `EventControllerIntegrationTest` |
| `DELETE` | `/api/events/{eventId}` | `VENUE` role; owning venue only; hard delete, `204` | `EventControllerIntegrationTest` |
| `POST` | `/api/events/{eventId}/images` | `VENUE` role; owning venue only (`multipart/form-data`, part `file`) | `EventControllerIntegrationTest` |
| `DELETE` | `/api/events/{eventId}/images/{imageId}` | `VENUE` role; owning venue only | `EventControllerIntegrationTest` |
| `GET` | `/api/events?page=&size=&cityId=&genreId=&upcoming=` | Public | `EventControllerIntegrationTest` |
| `GET` | `/api/events/filters` | Public | `EventControllerIntegrationTest` |
| `GET` | `/api/venues/me` | `VENUE` role | `VenueControllerIntegrationTest` |
| `PATCH` | `/api/venues/me` | `VENUE` role | `VenueControllerIntegrationTest` |
| `POST` | `/api/venues/me/images` | `VENUE` role (`multipart/form-data`, part `file`) | `VenueControllerIntegrationTest` |
| `DELETE` | `/api/venues/me/images/{imageId}` | `VENUE` role; owning venue only | `VenueControllerIntegrationTest` |
| `GET` | `/api/venues/me/events?page=&size=` | `VENUE` role; own events, past and future | `EventControllerIntegrationTest` |
| `POST` | `/api/contact` | Public; `201` | `ContactControllerIntegrationTest` |
| `GET` | `/actuator/health` | Public | `HealthEndpointIntegrationTest` |

The event feed returns upcoming events by default; pass `upcoming=false` to include past events.
`size` defaults to `10`. Pagination is validated, not capped: `page` must be `>= 0` and `size` must
be between `1` and `100`, otherwise the request is a `400`. The same rule applies to
`/api/venues/me/events`.

Event responses include `venueName` (the venue profile's public name when available, otherwise the
account name) and `venueImageUrl` (the profile's position-1 image at card width, or `null`).
`mainGenre` is never null in a response.

Event responses include an `images` array (empty when none): each image has `id`, `position`
(1-3), the source image's `width`/`height` after its EXIF orientation is applied (before
resizing), and `variants` with `size` (`card`/`medium`/`large`), a relative `url`, and the
variant's actual `width`/`height`. Uploads accept JPEG/PNG only, up to 10MB per file and 12MB per
request; an event has at most 3 images. Only the `VENUE` that owns the event may upload or delete
its images. Deletion removes the image first and cleans up stored files best-effort, so it still
returns `204` even if that cleanup fails (a rare orphaned file may remain).

Venue profiles are `VENUE`-only and resolved from the principal. A venue has at most 3 profile
images at positions 1-3 with no gaps; a fourth image is a `409`, and another venue's image is a
`404`. `venueType` is one of `BAR`, `CLUB`, `LIVE_MUSIC_VENUE`, `RESTAURANT`, `THEATRE`,
`COMMUNITY_HALL`, `OUTDOOR`, `OTHER`; an unknown or removed value is rejected with `400` because
Jackson cannot bind an enum name that is not in `VenueType`.

The public contact form accepts seven categories (`COMPLAINT`, `IMPROVEMENT`, `QUERY`,
`SITE_PROBLEM`, `CONTENT_REPORT`, `ACCOUNT_HELP`, `VENUE_PARTNERSHIP`), is capped at 5000
characters for the message and 16KB for the request body, and rate-limits each client IP (`429`).

`/actuator/health` is the only public non-`/api` **API** route. It is a public liveness probe
(no token) backing nginx and external uptime monitoring; it returns `200` with `status` `UP` while
the service is healthy, and only the `health` actuator endpoint is exposed. `/media/**` is the
other public path, but it is not an API endpoint: it serves static event and venue media (nginx in
production, the Spring resource handler in development).

Conventions (content type, JWT bearer auth, roles, SAST timestamps, CORS, error body shape, the
two different `403`s) are described in the generated document.
