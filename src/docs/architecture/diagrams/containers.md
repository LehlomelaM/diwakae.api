# Container diagram (C4 level 2)

Runtime/deployable pieces. In development the browser talks to the Vite dev server, which
proxies `/api` to the Spring Boot process. Production is live: nginx terminates TLS and proxies to
the API bound to loopback, PostgreSQL sits on the same VPS, and the built React assets are served
separately and call the API origin directly (the frontend origin is supplied through
`CORS_ALLOWED_ORIGINS`, `application.properties:19-24`).

```mermaid
flowchart TB
    subgraph browser["User's browser"]
        spa["React SPA<br/>diwakae.ui<br/>React 19 + React Router 6 + TanStack Query 5"]
        storage[("localStorage<br/>JWT token")]
        spa -.->|"reads/writes token"| storage
    end

    subgraph dev["Development - default profile"]
        vite["Vite dev server<br/>port 5173<br/>proxies /api to :8080"]
        devapi["Spring Boot REST API<br/>embedded Tomcat<br/>port 8080"]
        devdb[("H2 in-memory<br/>schema recreated each start<br/>Flyway disabled")]
    end

    subgraph prod["Production - Ubuntu VPS, profile prod"]
        nginx["nginx reverse proxy<br/>:443 Let's Encrypt TLS"]
        prodapi["Spring Boot REST API<br/>diwakae.jar under systemd<br/>127.0.0.1:8080 loopback<br/>Flyway applies V1/V2 at boot"]
        proddb[("PostgreSQL 18.6<br/>ddl-auto=validate")]
        monitor["External uptime monitor"]
    end

    spa -->|"HTTP JSON under /api"| vite
    vite -->|"proxy /api to http://localhost:8080"| devapi
    devapi -->|"Spring Data JPA / JDBC"| devdb

    spa -->|"prod: HTTPS /api, CORS allow-list"| nginx
    monitor -->|"HTTPS GET /actuator/health"| nginx
    nginx -->|"proxy_pass to loopback :8080"| prodapi
    prodapi -->|"Spring Data JPA / JDBC"| proddb
```

## Containers

| Container | Technology | Port | Source |
|---|---|---|---|
| React SPA | React 19.3.0, react-router-dom 6.30.6, @tanstack/react-query 5.104.1, Vite 7.3.6 | 5173 in dev | `diwakae.ui/package.json:14-19`, `diwakae.ui/vite.config.js:4-11` |
| Vite dev server | Vite proxy `/api` -> `http://localhost:8080` | 5173 | `diwakae.ui/vite.config.js:6-10` |
| Spring Boot REST API | Spring Boot 4.1.1, Spring Web/JPA/Security/Validation/Actuator, Java 21 | dev 8080; prod `127.0.0.1:8080` | `build.gradle:3,30-36`, `application.properties:3`, `application-prod.properties:12` |
| nginx reverse proxy | nginx + Let's Encrypt TLS for `api.<yourdomain>` | 80 (redirect) / 443 | `src/docs/deployment.md:272-319` |
| Dev database | H2 in-memory, schema recreated each start, Flyway disabled | — | `application-dev.properties:2-8,10-11` |
| Prod database | PostgreSQL 18.6, schema created by Flyway V1/V2 and validated by Hibernate | — | `application-prod.properties:3-7`, `src/main/resources/db/migration/` |
| Health probe | `GET /actuator/health`, public, answers `200 {"status":"UP"}` | — | `application.properties:5-6`, `config/SecurityConfig.java:166-172`, `HealthEndpointIntegrationTest.java:45-54` |
| JWT credential store | Browser `localStorage` under key `token` | — | `diwakae.ui/src/context/AuthProvider.jsx:6` |

## Communication

- Browser -> API: JSON over HTTP. In dev through the Vite proxy; in prod HTTPS through nginx
  (TLS terminated there) to the loopback-bound JAR. Public endpoints need no token;
  `POST /api/events` sends `Authorization: Bearer <token>`
  (`diwakae.ui/src/services/api.js:83-89`).
- Uptime monitor -> nginx -> API: HTTPS `GET /actuator/health`, unauthenticated, proxied to
  loopback; this is the only actuator endpoint exposed.
- API -> database: Spring Data JPA repositories over JDBC. In prod Flyway applies V1/V2 before
  Hibernate `validate` runs; in dev Flyway is disabled and Hibernate owns the schema.
- There is no message broker, cache server or external auth service.
