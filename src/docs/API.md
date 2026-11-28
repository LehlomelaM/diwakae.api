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
| `POST` | `/api/auth/register` | Public; `201` message only for a new **or already-registered** address, account starts unverified; `429` abuse limit | `AuthControllerIntegrationTest`, `AuthRateLimitIntegrationTest` |
| `POST` | `/api/auth/verify` | Public; exchanges a verification token for a JWT | `AuthControllerIntegrationTest` |
| `POST` | `/api/auth/resend` | Public; always `202`, never reveals account existence; `429` abuse limit | `AuthControllerIntegrationTest`, `AuthRateLimitIntegrationTest` |
| `POST` | `/api/auth/login` | Public; `403` body when the email is unverified; `429` abuse limit | `AuthControllerIntegrationTest`, `AuthRateLimitIntegrationTest` |
| `GET` | `/api/cities` | Public | `CityControllerIntegrationTest` |
| `GET` | `/api/genres` | Public | `GenreControllerIntegrationTest` |
| `POST` | `/api/events` | `VENUE` role | `EventControllerIntegrationTest` |
| `GET` | `/api/events/{eventId}` | Public | `EventControllerIntegrationTest` |
| `PATCH` | `/api/events/{eventId}` | `VENUE` role; owning venue only | `EventControllerIntegrationTest` |
| `DELETE` | `/api/events/{eventId}` | `VENUE` role; owning venue only; hard delete, `204` | `EventControllerIntegrationTest` |
| `POST` | `/api/events/{eventId}/images` | `VENUE` role; owning venue only (`multipart/form-data`, part `file`) | `EventControllerIntegrationTest` |
| `DELETE` | `/api/events/{eventId}/images/{imageId}` | `VENUE` role; owning venue only | `EventControllerIntegrationTest` |
| `PUT` | `/api/events/{eventId}/images/order` | `VENUE` role; owning venue only; reorders photos | `EventControllerIntegrationTest` |
| `GET` | `/api/events?page=&size=&cityId=&genreId=&upcoming=` | Public | `EventControllerIntegrationTest` |
| `GET` | `/api/events/filters` | Public | `EventControllerIntegrationTest` |
| `POST` | `/api/venues` | `VENUE` role; `201`, `venueName` required | `VenueControllerIntegrationTest` |
| `GET` | `/api/venues` | `VENUE` role; the caller's own venue pages | `VenueControllerIntegrationTest` |
| `GET` | `/api/venues/{venueId}` | Public | `VenueControllerIntegrationTest` |
| `PATCH` | `/api/venues/{venueId}` | `VENUE` role; owning account only | `VenueControllerIntegrationTest` |
| `POST` | `/api/venues/{venueId}/images` | `VENUE` role; owning account only (`multipart/form-data`, part `file`); `201` | `VenueControllerIntegrationTest` |
| `DELETE` | `/api/venues/{venueId}/images/{imageId}` | `VENUE` role; owning account and page only | `VenueControllerIntegrationTest` |
| `PUT` | `/api/venues/{venueId}/images/order` | `VENUE` role; owning account and page only; reorders photos | `VenueControllerIntegrationTest` |
| `GET` | `/api/venues/{venueId}/events?page=&size=` | Public; that venue page's events, past and future | `EventControllerIntegrationTest` |
| `POST` | `/api/contact` | Public; `201` | `ContactControllerIntegrationTest` |
| `GET` | `/actuator/health` | Public | `HealthEndpointIntegrationTest` |

## Authentication

Registration is deliberately enumeration-resistant. `POST /api/auth/register` answers `201 Created`
with the same body, `{"message":"Check your email to verify your account"}`, for both a genuinely
new address and an address that is already registered. A second account is not created and no
verification mail is sent for the duplicate. The identical response stops the endpoint from telling
a caller whether an address has an account; case differences do not change the answer because the
address is trimmed and lowercased before lookup.

`register`, `resend` and `login` answer `429 Too Many Requests` when the caller exceeds the abuse
limits, with the standard `ErrorResponse` body (`timestamp`, `status`, `error`, `message`):

- register: 5 requests per minute per client IP;
- login: 10 requests per minute per client IP, and 10 per 15 minutes per address;
- resend: 5 requests per 15 minutes per client IP, 3 per 15 minutes per address, and one request per
  address every 10 minutes.

A non-multipart request body larger than **64 KB** (`app.http.max-request-bytes`, default 65536) is
refused with `413` and the standard `ErrorResponse` while it streams, before deserialization.
Multipart photo uploads are exempt from this ceiling and use their own 10MB/12MB limits instead.
Event and venue `description` values are capped at **5,000 characters**; a longer value is a `400`
with the standard body.

`401` and `403` responses produced by the Spring Security filter chain are **status-only**: the
body is empty. They are not routed through `GlobalExceptionHandler` and deliberately carry no
`ErrorResponse`. This is a documented deviation from the JSON error envelope used for handled
exceptions; a *handled* `403` (for example an unverified login) still carries `ErrorResponse`. The
generated document describes both cases under Conventions and Error response.

The event feed returns upcoming events by default; pass `upcoming=false` to include past events.
`size` defaults to `10`. Pagination is validated, not capped: `page` must be `>= 0` and `size` must
be between `1` and `100`, otherwise the request is a `400`. The same rule applies to
`/api/venues/{venueId}/events`.

Creating an event requires `venueId`, the venue page the event belongs to; the caller must own that
page, otherwise the request is a `404`.

Event responses use `venueId` as the **venue page** id (`venue_profiles.id`), not the account id.
The account email is no longer returned. `venueName` is the venue page's public name (or `null` when no
summary is available), and `venueImageUrl` is the page's position-1 image at card width, or `null`.
`mainGenre` is never null in a response.

Event responses include an `images` array (empty when none): each image has `id`, `position`
(1-3), the source image's `width`/`height` after its EXIF orientation is applied (before
resizing), and `variants` with `size` (`card`/`medium`/`large`), a relative `url`, and the
variant's actual `width`/`height`. Position 1 is the cover image shown on event cards. Uploads
accept JPEG/PNG only, up to 10MB per file, 12MB per request and **25 megapixels**; an event has at
most 3 images. An image over the pixel ceiling is a `400` and the message tells the caller to shrink
the photo. If every image-processing slot is busy, the upload answers `429` with
`Image processing is busy right now; retry shortly`. Only the `VENUE` that owns the event may
upload, delete or reorder its images. Deletion removes the
image first and cleans up stored files best-effort, so it still returns `204` even if that cleanup
fails (a rare orphaned file may remain), and renumbers the survivors to positions `1..N`.

`PUT /api/events/{eventId}/images/order` and `PUT /api/venues/{venueId}/images/order` take
`{"imageIds": [...]}` listing the complete set of photo ids in the desired order. The first id
becomes position 1, the cover. The call returns the updated event or venue page; an empty list,
duplicate ids, wrong count or an id not owned by that event/page is a `400`, and another account's
resource is a `404`.

One `VENUE` account may own any number of venue pages. Creating, listing and editing pages is
`VENUE`-only; reading a page is public. Only the owning account may update a page or manage its
images, and another account's page is a `404`. A venue `description` is capped at 5,000 characters
(`400` otherwise). Photos are limited to **3 per venue page** at positions 1-3 with no gaps; a
fourth image is a `409`, and the same 25-megapixel ceiling and busy-`429` rule as event images
applies. Position 1 is the cover photo shown on event cards, and deleting a photo renumbers the
survivors to `1..N` in their existing order. `venueType`
is one of `BAR`, `CLUB`,
`LIVE_MUSIC_VENUE`, `RESTAURANT`, `THEATRE`, `COMMUNITY_HALL`, `OUTDOOR`, `OTHER`; an unknown or
removed value is rejected with `400` because Jackson cannot bind an enum name that is not in
`VenueType`.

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
