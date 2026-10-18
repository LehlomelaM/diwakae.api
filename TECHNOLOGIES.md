# Technologies

Stack chosen for MVP1 (Event Board). Backend in this directory (`diwakae`), frontend in the sibling `diwakae.ui`.

## Backend

| Tech | Version | Notes |
|---|---|---|
| Java (Temurin/JDK) | 21 LTS | Already installed on this machine at `/home/guest/Downloads/java/jdk-21.0.12.1+1`; `JAVA_HOME` set, `java`/`javac` on PATH. Used because it is the installed version and matches the Gradle toolchain (21). |
| Spring Boot | 4.1.1 | Web, Data JPA, Security, Validation starters. |
| Gradle | 9.7.1 | Run via the wrapper (`./gradlew`), no system Gradle needed. |
| PostgreSQL driver | runtime | `runtimeOnly` driver used by the live production profile (server: PostgreSQL 18.6). |
| H2 | runtime | Dev in-memory database. |
| Flyway | 12.4.0 via `spring-boot-starter-flyway` (Boot-managed) | Prod schema migrations: `db/migration/V1__baseline.sql` baseline, `V2__seed_reference_data.sql` reference data, `V3__normalize_user_emails.sql` email normalization; disabled in dev. |
| Actuator | managed by Boot 4.1.1 | Public `GET /actuator/health` liveness probe for nginx and uptime monitoring. |
| jjwt | 0.12.x | JWT token generation/validation (api/impl/jackson). |
| Lombok | — | Boilerplate reduction for entities. |

## Frontend (`diwakae.ui`)

| Tech | Notes |
|---|---|
| Node.js | 22 LTS — downloaded and extracted to `~/Downloads/node/`, added to `PATH`. |
| Vite | Build tool + dev server (see note below). |
| React | UI library. |
| react-router-dom | Client-side routing. |

## Decision: H2 for development

PostgreSQL is the production database (live; see below), but it is not installed on this development machine and there is no Docker, so a local Postgres server is non-trivial to set up on this environment. H2 provides an in-memory DB that requires zero setup and still exercises JPA/Hibernate exactly like Postgres would.

See [`src/docs/H2.md`](src/docs/H2.md) for connecting to the H2 console and troubleshooting.

## Production database (live)

Production runs PostgreSQL 18.6 on the same VPS as the API. The schema is created and evolved by
Flyway migrations; Hibernate only validates it on boot.

- `src/main/resources/application-prod.properties` reads the coordinates from environment
  variables (`SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`,
  `SPRING_DATASOURCE_PASSWORD`) and sets `spring.jpa.hibernate.ddl-auto=validate`.
- Flyway (`spring-boot-starter-flyway`, which pulls in the Boot 4 `spring-boot-flyway`
  auto-configuration, plus the `flyway-database-postgresql` runtime module; versions managed by
  Spring Boot) applies `src/main/resources/db/migration/V1__baseline.sql` (schema),
  `V2__seed_reference_data.sql` (4 cities, 7 genres) and `V3__normalize_user_emails.sql`
  automatically before JPA starts.
- The dev profile is unchanged: `application-dev.properties` disables Flyway
  (`spring.flyway.enabled=false`) and keeps Hibernate `create-drop` plus `import.sql`.
- The API ships as `build/libs/diwakae.jar` and runs under systemd behind nginx; the full runbook
  (env vars, TLS, backups, updates) is [`src/docs/deployment.md`](src/docs/deployment.md).
- `ProductionProfileIntegrationTest` boots the `prod` profile against a `postgres:18`
  Testcontainers container (Flyway history, seeded reference data, actuator health, H2 console off,
  role-protected event creation, CORS); it skips without Docker and runs in CI
  (`.github/workflows/ci.yml`).

## API

Full endpoint documentation (methods, request/response examples, auth, pagination) is generated
from the integration tests with Spring REST Docs. Write the narrative in
`src/docs/asciidoc/index.adoc`, run `./gradlew test asciidoctor`, and open
`build/docs/asciidoc/index.html`. [`src/docs/API.md`](src/docs/API.md) is a short index pointing at it.
Because the examples come from the tests, the docs build fails if the API and the documentation
disagree.

## What is Vite?

Vite is a fast frontend build tool and dev server (an alternative to webpack/CRA). It serves modules via native ES modules during development (near-instant startup and hot reload) and bundles for production with Rollup.