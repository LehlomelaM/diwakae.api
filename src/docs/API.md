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
| `POST` | `/api/auth/register` | Public | `AuthControllerIntegrationTest` |
| `POST` | `/api/auth/login` | Public | `AuthControllerIntegrationTest` |
| `GET` | `/api/cities` | Public | `CityControllerIntegrationTest` |
| `GET` | `/api/genres` | Public | `GenreControllerIntegrationTest` |
| `POST` | `/api/events` | `VENUE` role | `EventControllerIntegrationTest` |
| `POST` | `/api/events/{eventId}/images` | `VENUE` role; owning venue only (`multipart/form-data`, part `file`) | `EventControllerIntegrationTest` |
| `DELETE` | `/api/events/{eventId}/images/{imageId}` | `VENUE` role; owning venue only | `EventControllerIntegrationTest` |
| `GET` | `/api/events?page=&size=&cityId=&genreId=&upcoming=` | Public | `EventControllerIntegrationTest` |
| `GET` | `/api/events/filters` | Public | `EventControllerIntegrationTest` |
| `GET` | `/actuator/health` | Public | `HealthEndpointIntegrationTest` |

The event feed returns upcoming events by default; pass `upcoming=false` to include past events.
`size` defaults to `10` and is capped at `50`.

Event responses include an `images` array (empty when none): each image has `id`, `position`
(1-3), the source image's `width`/`height` after its EXIF orientation is applied (before
resizing), and `variants` with `size` (`card`/`medium`/`large`), a relative `url`, and the
variant's actual `width`/`height`. Uploads accept JPEG/PNG only, up to 10MB per file and 12MB per
request; an event has at most 3 images. Only the `VENUE` that owns the event may upload or delete
its images. Deletion removes the image first and cleans up stored files best-effort, so it still
returns `204` even if that cleanup fails (a rare orphaned file may remain).

`/actuator/health` is the only public non-`/api` **API** route. It is a public liveness probe
(no token) backing nginx and external uptime monitoring; it returns `200` with `status` `UP` while
the service is healthy, and only the `health` actuator endpoint is exposed. `/media/**` is the
other public path, but it is not an API endpoint: it serves static event media (nginx in
production, the Spring resource handler in development).

Conventions (content type, JWT bearer auth, roles, SAST timestamps, CORS, error body shape) are
described in the generated document.
