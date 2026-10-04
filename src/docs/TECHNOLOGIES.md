# Technologies

Stack chosen for MVP1 (Event Board). Backend in this directory (`diwakae`), frontend in the sibling `diwakae.ui`.

## Backend

| Tech | Version | Notes |
|---|---|---|
| Java (Temurin/JDK) | 21 LTS | Already installed on this machine at `/home/guest/Downloads/java/jdk-21.0.12.1+1`; `JAVA_HOME` set, `java`/`javac` on PATH. Used because it is the installed version and matches the Gradle toolchain (21). |
| Spring Boot | 4.1.1 | Web, Data JPA, Security, Validation starters. |
| Gradle | 9.7.1 | Run via the wrapper (`./gradlew`), no system Gradle needed. |
| PostgreSQL driver | runtime | On classpath for later; see migration below. |
| H2 | runtime | Dev database. |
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

PostgreSQL is the production target (per the spec), but it is not installed on this machine and there is no Docker, so a local Postgres server is non-trivial to set up on this environment. H2 provides an in-memory DB that requires zero setup and still exercises JPA/Hibernate exactly like Postgres would.

See [`H2.md`](H2.md) for connecting to the H2 console and troubleshooting.

To switch to PostgreSQL later:

1. Provide a running Postgres instance and a database (e.g. `diwakae`).
2. Replace the `spring.datasource.*` block in `src/main/resources/application.properties` with:

   ```properties
   spring.datasource.url=jdbc:postgresql://localhost:5432/diwakae
   spring.datasource.driver-class-name=org.postgresql.Driver
   spring.datasource.username=postgres
   spring.datasource.password=yourpassword
   spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.PostgreSQLDialect
   ```

3. The `org.postgresql:postgresql` driver is already a `runtimeOnly` dependency, so no `build.gradle` change is required.

## API

Full endpoint documentation (methods, request/response examples, auth, pagination) is generated
from the integration tests with Spring REST Docs. Write the narrative in
`src/docs/asciidoc/index.adoc`, run `./gradlew test asciidoctor`, and open
`build/docs/asciidoc/index.html`. [`API.md`](API.md) is a short index pointing at it. Because the
examples come from the tests, the docs build fails if the API and the documentation disagree.

## What is Vite?

Vite is a fast frontend build tool and dev server (an alternative to webpack/CRA). It serves modules via native ES modules during development (near-instant startup and hot reload) and bundles for production with Rollup.