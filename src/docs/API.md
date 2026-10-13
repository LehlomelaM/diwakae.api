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
| `GET` | `/api/events?page=&size=&cityId=&genreId=&upcoming=` | Public | `EventControllerIntegrationTest` |
| `GET` | `/api/events/filters` | Public | `EventControllerIntegrationTest` |
| `GET` | `/actuator/health` | Public | `HealthEndpointIntegrationTest` |

The event feed returns upcoming events by default; pass `upcoming=false` to include past events.
`size` defaults to `10` and is capped at `50`.

`/actuator/health` is the only non-`/api` endpoint in the public HTTP surface. It is a public
liveness probe (no token) backing nginx and external uptime monitoring; it returns `200` with
`status` `UP` while the service is healthy, and only the `health` actuator endpoint is exposed.

Conventions (content type, JWT bearer auth, roles, SAST timestamps, CORS, error body shape) are
described in the generated document.
