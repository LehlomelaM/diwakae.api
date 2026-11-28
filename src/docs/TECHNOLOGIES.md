# Technologies

Stack chosen for MVP1 (Event Board). Backend in this directory (`diwakae`), frontend in the sibling `diwakae.ui`.

## Backend

| Tech | Version | Notes |
|---|---|---|
| Java (Temurin/JDK) | 21 LTS | Required and must be installed first: on Ubuntu 26.04, `sudo apt install openjdk-21-jdk` (21.0.12.1). Matches the Gradle toolchain (21). `./gradlew` needs `java` on `PATH` or `JAVA_HOME` set; it downloads Gradle 9.7.1 itself on first run. |
| Spring Boot | 4.1.1 | Web, Data JPA, Security, Validation starters. |
| Gradle | 9.7.1 | Run via the wrapper (`./gradlew`), no system Gradle needed. |
| PostgreSQL driver | runtime | `runtimeOnly` driver used by the live production profile (server: PostgreSQL 18.6). |
| H2 | runtime | Dev in-memory database. |
| Flyway | 12.4.0 via `spring-boot-starter-flyway` (Boot-managed) | Prod schema migrations: `V1__baseline.sql` baseline through `V10__events_require_venue_profile.sql` (reference data, email normalization, event images, venue profiles, email verification, event-date index, contact messages, multi-page venues); disabled in dev. |
| Actuator | managed by Boot 4.1.1 | Public `GET /actuator/health` liveness probe for nginx and uptime monitoring. |
| Spring Mail (Jakarta Mail) | managed by Boot 4.1.1 | Verification email and site-inbox notification. `MailService` returns `DeliveryOutcome` (`HANDED_OFF`, `SKIPPED`, `FAILED`) after an asynchronous hand-off; with no `spring.mail.host` (dev) it returns `SKIPPED`. |
| metadata-extractor | 2.21.0 (Maven Central current stable) | Reads EXIF orientation/metadata from uploaded event and venue images before the 480/960/1600 px JPEG variants are generated; the only image dependency added. |
| jjwt | 0.12.x | JWT token generation/validation (api/impl/jackson). |

## Frontend (`diwakae.ui`)

| Tech | Notes |
|---|---|
| Node.js | 22 LTS — needed for this frontend only, never for the backend. `sudo apt install nodejs` (22.22.1) or nodejs.org. Scripts call `node node_modules/...`, so no global Vite or `npx` is needed. |
| Vite | Build tool + dev server (see note below). |
| React | UI library. |
| react-router-dom | Client-side routing. |

## Decision: H2 for development

PostgreSQL is the production database (live; see below), but it is not installed on this development machine and there is no Docker, so a local Postgres server is non-trivial to set up on this environment. H2 provides an in-memory DB that requires zero setup and still exercises JPA/Hibernate exactly like Postgres would.

See [`H2.md`](H2.md) for connecting to the H2 console and troubleshooting.

## Decision: local media storage for event and venue images

Event images (at most 3 per event) and venue-page images (at most 3 per page) are stored on the API
host's local disk, not in PostgreSQL and not in an object store. The `event_images` row (Flyway V4)
or `venue_images` row (Flyway V5) records `object_key`, `position` and the image dimensions; the JPEG
files themselves are written under `app.media.root`:

- dev: `./build/media` (inside the git-ignored `build/` directory),
- prod: `/opt/diwakae/media` (default; override with `APP_MEDIA_ROOT`).

Each upload produces JPEG variants at **480, 960 and 1600 px**. nginx serves `/media/` from
the prod directory with a one-year immutable cache; `SecurityConfig` permits `GET /media/**` and
role-gates the image upload/delete routes. Uploads are capped at 10 MB per file and 12 MB per
request (`spring.servlet.multipart.*`), with nginx allowing 13m only on the upload route.

Variant files are written **`0644`** (`rw-r--r--`) into per-event or per-venue directories created by the services;
those directories are traversable under the service's umask (normally `0755` with umask `022`), so
the nginx workers, which run as `www-data`, can serve the files directly. Verify the effective modes
with `namei -l /opt/diwakae/media`; the JDK temp-file default of `0600` for the files would make
every variant a 403. Image deletion is **DB-first with best-effort file cleanup**: the
`event_images` row delete commits before the variant files are removed, and a filesystem failure is
logged while the request still succeeds (204). The row is never rolled back because a file delete
failed, so a rare orphaned file may need periodic cleanup.

Trade-off: no extra infrastructure at MVP scale, but media is tied to one VPS and must be included
in the backup job (see [`deployment.md`](deployment.md), Phase 4). Move to S3-compatible object
storage before running multiple app instances or when offsite durability is required.

## Production database (live)

Production runs PostgreSQL 18.6 on the same VPS as the API. The schema is created and evolved by
Flyway migrations; Hibernate only validates it on boot.

- `src/main/resources/application-prod.properties` reads the coordinates from environment
  variables (`SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`,
  `SPRING_DATASOURCE_PASSWORD`) and sets `spring.jpa.hibernate.ddl-auto=validate`.
- Flyway (`spring-boot-starter-flyway`, which pulls in the Boot 4 `spring-boot-flyway`
  auto-configuration, plus the `flyway-database-postgresql` runtime module; versions managed by
  Spring Boot) applies `src/main/resources/db/migration/V1__baseline.sql` (schema),
  `V2__seed_reference_data.sql` (4 cities, 7 genres) and the later migrations
  (`V3` email normalization through `V10` venue-profile ownership) automatically before JPA starts.
- The dev profile is unchanged: `application-dev.properties` disables Flyway
  (`spring.flyway.enabled=false`) and keeps Hibernate `create-drop` plus `import.sql`.
- The API ships as `build/libs/diwakae.jar` and runs under systemd behind nginx; the full runbook
  (env vars, TLS, backups, updates) is [`deployment.md`](deployment.md).
- `ProductionProfileIntegrationTest` boots the `prod` profile against a `postgres:18`
  Testcontainers container (Flyway history V1..V10, event-image schema, seeded reference data,
  actuator health, H2 console off, role-protected event creation, CORS); it skips without Docker
  and runs in CI (`.github/workflows/ci.yml`).

## API

Full endpoint documentation (methods, request/response examples, auth, pagination) is generated
from the integration tests with Spring REST Docs. Write the narrative in
`src/docs/asciidoc/index.adoc`, run `./gradlew test asciidoctor`, and open
`build/docs/asciidoc/index.html`. [`API.md`](API.md) is a short index pointing at it. Because the
examples come from the tests, the docs build fails if the API and the documentation disagree.

The MVP2 document covers registration with email verification (`/api/auth/register`,
`/api/auth/verify`, `/api/auth/resend`), the unverified-login `403`, public event detail, event
patch and hard delete, the authenticated venue's own event list, venue profiles and profile images,
and the public contact form. Registration documents its enumeration-resistant `201`-only response:
a new and an already-registered address get the same body, and only a new address receives mail.
The auth endpoints document their `429` abuse limits, and the JWT pass is documented as valid for
2 hours. Pagination is documented as validated (`page >= 0`, `1 <= size <= 100`), not capped. The
venue-profile endpoints and the contact error paths are backed by generated snippets too.

## What is Vite?

Vite is a fast frontend build tool and dev server (an alternative to webpack/CRA). It serves modules via native ES modules during development (near-instant startup and hot reload) and bundles for production with Rollup.