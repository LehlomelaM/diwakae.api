# Deployment and runtime

Two Spring profiles. `spring.profiles.default=dev` means a bare `./gradlew bootRun` uses H2 and
the seed data; production activates its profile explicitly with `SPRING_PROFILES_ACTIVE=prod`
(`application.properties:8-10`). Production is live on an Ubuntu VPS: nginx terminates TLS,
systemd runs the JAR as a non-root user, and PostgreSQL is local to the same box.

```mermaid
flowchart LR
    subgraph dev["Development - default profile"]
        devfe["Vite dev server :5173"]
        devapi["Spring Boot :8080<br/>profile dev"]
        devdb[("H2 in-memory<br/>jdbc:h2:mem:diwakae<br/>ddl-auto=create-drop<br/>Flyway disabled")]
        devconsole["H2 console<br/>/h2-console"]
        devfe -->|"/api proxy"| devapi
        devapi --> devdb
        devapi --> devconsole
    end

    subgraph prod["Production - Ubuntu VPS, profile prod"]
        prodhost["Static React build<br/>served separately"]
        monitor["External uptime monitor"]
        nginx["nginx :443<br/>Let's Encrypt TLS<br/>reverse proxy"]
        prodapi["diwakae.jar<br/>systemd, non-root service user<br/>127.0.0.1:8080"]
        proddb[("PostgreSQL 18.6<br/>local to the box")]
        ossec["OS hardening: UFW 22/80/443 only,<br/>fail2ban, unattended-upgrades, UTC"]

        prodhost -->|"HTTPS /api, CORS allow-list"| nginx
        monitor -->|"HTTPS GET /actuator/health"| nginx
        nginx -->|"proxy_pass to loopback"| prodapi
        prodapi -->|"JDBC: Flyway V1/V2, then ddl-auto=validate"| proddb
        ossec -.->|"host-level controls"| prodapi
    end
```

## Configuration by environment

| Concern | Dev | Prod | Source |
|---|---|---|---|
| Profile | `dev` by default | `prod` via `SPRING_PROFILES_ACTIVE` | `application.properties:8-10` |
| Datasource | `jdbc:h2:mem:diwakae;DB_CLOSE_DELAY=-1`, user `sa`, empty password | `SPRING_DATASOURCE_URL`, `SPRING_DATASOURCE_USERNAME`, `SPRING_DATASOURCE_PASSWORD` | `application-dev.properties:2-5`, `application-prod.properties:3-5` |
| Schema | `ddl-auto=create-drop` (Hibernate creates it) | Flyway applies V1/V2, then `ddl-auto=validate` proves entities and migration agree | `application-dev.properties:6`, `application-prod.properties:6` |
| Migrations | disabled (`spring.flyway.enabled=false`) | `flyway-core` + `flyway-database-postgresql` run on boot before JPA starts | `application-dev.properties:10-11`, `build.gradle:35,40`, `src/main/resources/db/migration/V1__baseline.sql`, `V2__seed_reference_data.sql` |
| Seed data | `import.sql` demo venue + ~30 events | V2 reference data only: 4 cities, 7 genres | `import.sql:1-5`, `V2__seed_reference_data.sql:1-2` |
| Dialect | `org.hibernate.dialect.H2Dialect` | `org.hibernate.dialect.PostgreSQLDialect` | `application-dev.properties:7`, `application-prod.properties:7` |
| H2 console | enabled at `/h2-console`, framed with `SAMEORIGIN` on that path only (`DENY` elsewhere) | disabled | `application-dev.properties:8`, `application-prod.properties:8`, `config/SecurityConfig.java:43-44,69-77` |
| Server port | 8080 | 8080 | `application.properties:3` |
| Bind address | all interfaces (default) | loopback `127.0.0.1`, so only nginx reaches Tomcat | `application-prod.properties:12` |
| Proxy headers | n/a | `server.forward-headers-strategy=framework` (honours `X-Forwarded-*` from nginx) | `application-prod.properties:11` |
| JWT secret / lifetime | placeholder secret, 86 400 000 ms (24 h) | real secret via `APP_JWT_SECRET` env var | `application.properties:12-17` |
| CORS origins | `http://localhost:5173` default plus `http://localhost:*` pattern | `CORS_ALLOWED_ORIGINS` env var (e.g. `https://app.<yourdomain>`) | `application.properties:19-24`, `application-dev.properties:13-17`, `config/CorsConfig.java:29-63` |
| Health probe | endpoint reachable directly | `GET /actuator/health` public through nginx | `application.properties:5-6`, `config/SecurityConfig.java:166-172` |
| Artifact | `./gradlew bootRun` from source | `build/libs/diwakae.jar` under systemd as user `diwakae` | `build.gradle:76-78`, `src/docs/deployment.md:220-270` |

## Running it

```bash
# Backend, dev profile (H2 + seed data)
./gradlew bootRun                 # http://localhost:8080, /h2-console

# Frontend dev server
cd ../diwakae.ui && npm run dev    # http://localhost:5173, proxies /api to :8080

# Build / package
./gradlew clean build             # tests + build/libs/diwakae.jar
./gradlew test asciidoctor        # REST Docs snippets + rendered API doc
npm run build                     # static React bundle in diwakae.ui/dist
```

Production does not run Gradle: the pre-built `diwakae.jar` is installed under `/opt/diwakae` and
started by systemd with an env file (`/etc/diwakae/diwakae.env`). The full runbook - hardening,
PostgreSQL, nginx/TLS, backups, updates and rollback - is `src/docs/deployment.md`.

## Operational notes

- **Schema evolution is Flyway's job in prod.** `V1__baseline.sql` must match the JPA entities
  because `ddl-auto=validate` checks it on every boot; `V2__seed_reference_data.sql` carries the
  reference data. Fix forward with a new migration, never `flyway clean`, and `pg_dump` before a
  release that contains a migration (`src/docs/deployment.md:333-346`).
- **Backups are planned, not installed (TODO).** The daily `pg_dump -Fc` cron and 14-day retention
  script live in `src/docs/deployment.md:208-218`; the weekly offsite copy and the tested restore
  are still outstanding (`src/docs/deployment.md:388`).
- **Loopback bind plus proxy.** Tomcat listens on `127.0.0.1:8080`, nginx is the only process that
  can reach it, and nginx terminates TLS for `api.<yourdomain>` and forwards `X-Forwarded-*`
  (`application-prod.properties:11-12`, `src/docs/deployment.md:272-319`).
- **Health is the only exposed actuator endpoint**, permitted without a token so nginx and external
  uptime monitors can probe it (`application.properties:5-6`, `config/SecurityConfig.java:166-172`).
- **OS level:** dedicated deploy user, key-only SSH with root login disabled, UFW allowing only
  22/80/443, fail2ban, unattended-upgrades and timezone UTC (`src/docs/deployment.md:164-180`).
- **JWT secret:** the committed placeholder in `application.properties:16` must not be used in
  prod; rotate via `APP_JWT_SECRET`, knowing that rotation invalidates every outstanding token
  (`application.properties:12-17`).
- **CORS:** the prod frontend origin comes from `CORS_ALLOWED_ORIGINS`; the committed default is
  still the Vite dev origin and the `application.properties` TODO comment still says the origin is
  to be supplied (`application.properties:19-24`).
