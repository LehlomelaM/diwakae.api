# Diwakae — Architecture

How the Diwakae event board is put together, grounded in the source. The backend lives in this
repository (`diwakae`); the React frontend is the sibling repository
[`diwakae.ui`](../../../../diwakae.ui) (`/mnt/sda2/Diwakae.api/diwakae.ui`, git branch `main`). This
document is the index; each section links a standalone diagram file under
[`diagrams/`](diagrams/) with the full rationale and source citations.

> Scope note: this repository's own docs convention is `src/docs/`. `src/docs/architecture/` is a
> complementary location for architecture material; the existing `src/docs/` API and H2 documents
> were left untouched.

## Technology narrative

MVP1 is a two-tier web application: a stateless Spring Boot JSON API over a relational database,
and a React single-page app that consumes it. There is no third-party auth, queue or cache.

### Backend (`diwakae`)

| Technology | Version | Role | Where configured / used |
|---|---|---|---|
| Java | 21 (toolchain) | Language/runtime | `build.gradle:13-17` |
| Spring Boot | 4.1.1 | Framework, embedded Tomcat | `build.gradle:5` |
| Gradle | 9.7.1 | Build, run, test, docs | `gradle/wrapper/gradle-wrapper.properties` |
| Spring Web (MVC) | managed by Boot 4.1.1 | REST controllers, JSON | `build.gradle:32` |
| Spring Data JPA | managed by Boot 4.1.1 | Repositories, paging, specifications | `build.gradle:33` |
| Spring Security | 7.1 line, managed by Boot 4.1.1 | Stateless filter chain, route rules, BCrypt | `build.gradle:34`, `config/SecurityConfig.java` |
| Jakarta Bean Validation | managed by Boot 4.1.1 | Request DTO constraints | `build.gradle:35`, `event/dto/EventRequest.java` |
| Spring Boot Actuator | managed by Boot 4.1.1 | Public `GET /actuator/health` liveness probe for nginx/uptime monitoring | `build.gradle:36`, `application.properties:5-6`, `config/SecurityConfig.java:166-172` |
| jjwt | 0.12.6 | JWT sign/verify (HS256) | `build.gradle:46,48-49`, `auth/JwtService.java` |
| Jackson (via Boot) | managed by Boot 4.1.1 | JSON serialization, REST Docs snippets | `auth/dto/AuthResponse.java` etc. |
| Flyway | 12.4.0 (Boot-managed) | Prod schema migration: V1 baseline + V2 reference seed; disabled in dev | `build.gradle:42,50`, `src/main/resources/db/migration/`, `application-dev.properties:10-11` |
| H2 | managed by Boot 4.1.1 | Dev in-memory database | `build.gradle:51-52`, `application-dev.properties:2-8` |
| PostgreSQL driver | managed by Boot 4.1.1 | Prod database driver (production server: PostgreSQL 18.6) | `build.gradle:53`, `application-prod.properties:3-7` |
| Spring REST Docs | 4.0.1 | API docs generated from integration tests | `build.gradle:57,66` |
| Asciidoctor | 5.0.2 | Renders the REST Docs book | `build.gradle:7,81-85` |

### Frontend (`diwakae.ui`)

| Technology | Version | Role | Where configured / used |
|---|---|---|---|
| Node.js | 22 LTS | Runtime/tooling | `diwakae.ui/docs/TECHNOLOGIES.md:11` |
| React / ReactDOM | 19.3.0 | UI library | `diwakae.ui/package.json:16-17` |
| react-router-dom | 6.30.6 | Data-router routing, guards, scroll restoration | `diwakae.ui/src/router.jsx`, `src/main.jsx` |
| @tanstack/react-query | 5.104.1 | Server-state cache, retries, keep-previous-data | `diwakae.ui/src/context/QueryProvider.jsx`, `src/hooks/useEvents.js` |
| Vite | 7.3.6 | Dev server + Rollup build + `/api` proxy | `diwakae.ui/vite.config.js` |
| Vitest + Testing Library | 5.0.2 / 16.x | Colocated unit tests | `diwakae.ui/package.json:10,22-24` |
| native `fetch()` | — | HTTP; centralised in one module | `diwakae.ui/src/services/api.js` |

## How a request flows

A partygoer opens the app and the feed loads:

1. `diwakae.ui/src/main.jsx` mounts `<RouterProvider>`; `src/router.jsx` resolves `/` to
   `src/pages/Home.jsx` inside the `src/App.jsx` layout (providers + `Navbar`).
2. `Home.jsx:54-55` calls `useEvents` and `useEventFilters`. `useEvents`
   (`src/hooks/useEvents.js:26-35`) issues a TanStack Query keyed on page/size/city/genre;
   `useEventFilters` fetches the combined filter payload in one call.
3. Both hooks call `src/services/api.js`, the only module that touches `fetch`. It builds
   `GET /api/events?page=&size=&cityId=&genreId=` and `GET /api/events/filters`.
4. In dev the Vite server proxies `/api` to `http://localhost:8080`
   (`diwakae.ui/vite.config.js:8-10`).
5. On the backend, `config/SecurityConfig.java:109-124` lets both public GETs through. Spring MVC
   routes to `event/EventController.getEvents` / `.getFilters`.
6. `event/EventFeedService.getEvents` builds an `EventPageRequest`, whose canonical constructor
   validates `page >= 0` and `1 <= size <= 100` and rejects anything outside that range with
   `400`, and sorts by `eventDate` ascending (`event/EventPageRequest.java:19-30`). It turns the
   `EventFilter` record into a JPA `PredicateSpecification`
   (`event/EventFilter.java:34-46`).
7. `event/EventRepository.findAll` runs the query with an `@EntityGraph` for `city`
   (`event/EventRepository.java:19-21`), returning a `Page<Event>`.
8. `event/EventResponseMapper.toPage` maps entities to `EventResponse`, normalizes dates to SAST
   (`+02:00`) and looks up venue summaries once per page (`event/EventResponseMapper.java:50-53`),
   and the controller returns `200` JSON.
9. TanStack Query caches the page; `Home.jsx` renders `EventCard`/`FeaturedEventCard` with
   `mainGenre`, date and city.

A venue creates an event: `Register` creates an unverified account, `Login` (or the emailed
verification link) obtains the JWT, and the app stores it in `localStorage`
(`AuthProvider.jsx:6-20`); `POST /api/events` then sends
`Authorization: Bearer <token>`. `JwtAuthenticationFilter` parses the token into an
`AuthenticatedUser` and populates the `SecurityContext`; `SecurityConfig` requires
`hasRole("VENUE")`; `EventController.createEvent` receives the principal via
`@AuthenticationPrincipal` and `EventService.createEvent` checks venue-page ownership through
`EventAccess.requireVenueOwned`, validates genres/city, persists the event plus its ordered
`EventGenre` links, and returns the created `EventResponse` through `EventResponseMapper`
(`event/EventService.java:68-86`, `event/EventAccess.java:26-31`).

Operations probe the API: an external uptime monitor calls `GET /actuator/health` over HTTPS,
nginx terminates TLS and proxies to the loopback-bound JAR, and `SecurityConfig` permits the
endpoint without a token (`config/SecurityConfig.java:166-172`); it answers `200 {"status":"UP"}`
(`HealthEndpointIntegrationTest.java:45-54`), which is the signal the monitor alerts on.

Full step-by-step call chains with failure branches are in
[diagrams/sequences.md](diagrams/sequences.md).

## Diagram index

| # | Diagram | Covers |
|---|---|---|
| 1 | [System context](#1-system-context-c4-l1) | Actors, external systems, the app as a black box |
| 2 | [Containers](#2-container-diagram-c4-l2) | SPA, Vite, Spring Boot, nginx/TLS, database, JWT storage |
| 3 | [Components](#3-backend-component-diagram-c4-l3) | Packages and their dependencies |
| 4 | [Sequences](diagrams/sequences.md) | Feed read, register/login, create event, health probe (with failures) |
| 5 | [Data model](#4-data-model-erd) | Tables, keys, constraints |
| 6 | [Deployment](#5-deployment-and-runtime) | Dev vs prod profiles, nginx/TLS, ports, datastores |
| 7 | [Frontend flow](#6-frontend-route-and-data-flow) | Routes, guards, hooks, API calls |

### 1. System context (C4 L1)

```mermaid
flowchart TB
    user["Partygoer<br/>role USER"]
    venue["Venue<br/>role VENUE"]
    monitor["Uptime monitor<br/>external service"]
    system["Diwakae Event Board<br/>React SPA + Spring Boot REST API<br/>nginx + TLS in production"]
    db[("Relational database<br/>H2 in-memory dev / PostgreSQL 18.6 prod")]

    user -->|"browses the public event feed over HTTPS, JSON"| system
    venue -->|"registers / logs in, posts events over HTTPS, JSON"| system
    monitor -->|"probes GET /actuator/health over HTTPS"| system
    system -->|"reads and writes users, cities, genres, events via JPA"| db
```

Detail: [diagrams/system-context.md](diagrams/system-context.md).

### 2. Container diagram (C4 L2)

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

Detail: [diagrams/containers.md](diagrams/containers.md).

### 3. Backend component diagram (C4 L3)

```mermaid
flowchart TB
    subgraph web["HTTP layer - Spring MVC controllers"]
        authc["AuthController<br/>/api/auth"]
        eventc["EventController<br/>/api/events"]
        venuec["VenueController<br/>/api/venues"]
        venueeventsc["VenueEventsController<br/>/api/venues/{venueId}/events"]
        cityc["CityController<br/>/api/cities"]
        genrec["GenreController<br/>/api/genres"]
    end

    subgraph security["config + auth - security"]
        secconfig["SecurityConfig<br/>filter chain, headers, route rules, BCrypt"]
        corsconfig["CorsConfig<br/>CORS origin allow-list"]
        jwtfilter["JwtAuthenticationFilter<br/>case-insensitive Bearer parsing"]
        jwtservice["JwtService<br/>sign and verify HS256 tokens"]
        jwtclaimtimes["JwtClaimTimes<br/>Instant to JJWT Date adapter"]
        authservice["AuthService<br/>register, verify, resend, login"]
        credentialsverifier["CredentialsVerifier<br/>401 vs unverified 403"]
        authuser["AuthenticatedUser<br/>typed principal record"]
        dtoauth["dto<br/>RegisterRequest, LoginRequest, AuthResponse"]
    end

    subgraph user["user"]
        useraccountservice["UserAccountService<br/>find, register, markVerified, authenticate"]
        userentity["User<br/>entity"]
        userrepo["UserRepository"]
        role["Role<br/>VENUE, USER"]
    end

    subgraph event["event"]
        eventservice["EventService<br/>create, patch, delete, detail"]
        eventfeedservice["EventFeedService<br/>feed, venue events, filters"]
        eventimageservice["EventImageService<br/>upload, delete, reorder"]
        eventaccess["EventAccess<br/>venue-page ownership checks"]
        eventresponsemapper["EventResponseMapper<br/>entity to response, page mapping"]
        eventpagerequest["EventPageRequest<br/>validated page/size and sort"]
        eventimageorder["EventImageOrder<br/>validated reorder request"]
        eventfilter["EventFilter<br/>PredicateSpecification composition"]
        eventrepo["EventRepository<br/>JpaRepository + JpaSpecificationExecutor"]
        eventimagerepo["EventImageRepository<br/>image rows"]
        evententity["Event<br/>entity"]
        eventimageentity["EventImage<br/>entity"]
        eventgenre["EventGenre<br/>join entity with position"]
        dtoevent["dto<br/>EventRequest, EventResponse, EventGenreResponse, EventFiltersResponse, EventDateRangeResponse"]
    end

    subgraph image["event.image - shared image pipeline"]
        imageprocessor["ImageProcessor<br/>decode, orient, resize, encode"]
        exiforientation["ExifOrientation<br/>eight EXIF transforms"]
        imagestorage["ImageStorage<br/>local variant files"]
        mediaurlbuilder["MediaUrlBuilder<br/>relative variant URLs"]
    end

    subgraph venue["venue"]
        venueservice["VenueService<br/>thin VenueSummaryProvider adapter"]
        venueprofileservice["VenueProfileService<br/>create, list, read, update"]
        venueimageservice["VenueImageService<br/>upload, delete, reorder"]
        venuemapper["VenueResponseMapper<br/>entity to response"]
        venrepo["VenueProfileRepository"]
        venimgrepo["VenueImageRepository"]
        venprofile["VenueProfile<br/>entity"]
        venimage["VenueImage<br/>entity"]
        dtovenue["dto<br/>VenueCreateRequest, VenueProfileResponse, VenueImageResponse"]
    end

    subgraph city["city"]
        cityservice["CityService"]
        cityrepo["CityRepository"]
        cityentity["City<br/>entity"]
    end

    subgraph genre["genre"]
        genreservice["GenreService"]
        genrerepo["GenreRepository"]
        genreentity["Genre<br/>entity"]
    end

    subgraph mail["mail"]
        mailservice["MailService<br/>returns DeliveryOutcome"]
        smtpservice["SmtpMailService<br/>prepare, hand off, log"]
        mailcomposer["MailMessageComposer<br/>MimeMessage shape"]
        deliveryoutcome["DeliveryOutcome<br/>HANDED_OFF, SKIPPED, FAILED"]
    end

    subgraph common["common"]
        exhandler["GlobalExceptionHandler<br/>@RestControllerAdvice"]
        errorfactory["ErrorResponseFactory<br/>single error body"]
        validationformatter["ValidationErrorFormatter<br/>field messages"]
        errresponse["ErrorResponse<br/>timestamp, status, error, message"]
        errmsgs["ErrorMessages<br/>shared constants"]
    end

    health["Actuator health endpoint<br/>GET /actuator/health"]

    authc --> authservice
    authservice --> useraccountservice
    authservice --> credentialsverifier
    authservice --> jwtservice
    authservice --> mailservice
    authservice --> dtoauth
    credentialsverifier --> useraccountservice
    useraccountservice --> userrepo
    useraccountservice --> role
    userrepo --> userentity
    userentity --> role

    secconfig -.->|"CORS source"| corsconfig
    secconfig --> jwtfilter
    secconfig -.->|"permit / hasRole(VENUE)"| authc
    secconfig -.->|"permit public reads"| eventc
    secconfig -.->|"permit public venue reads"| venueeventsc
    secconfig -.->|"hasRole(VENUE) / public page"| venuec
    secconfig -.->|"permit GET /actuator/health"| health
    jwtfilter --> jwtservice
    jwtservice --> jwtclaimtimes
    jwtservice --> authuser
    authuser --> role

    eventc --> eventservice
    eventc --> eventfeedservice
    eventc --> eventimageservice
    eventc --> authuser
    eventc --> dtoevent
    venueeventsc --> eventfeedservice

    eventservice --> eventrepo
    eventservice --> eventaccess
    eventservice --> eventresponsemapper
    eventservice --> eventimageservice
    eventfeedservice --> eventrepo
    eventfeedservice --> eventpagerequest
    eventfeedservice --> eventfilter
    eventfeedservice --> eventresponsemapper
    eventfeedservice --> cityservice
    eventfeedservice --> genreservice
    eventimageservice --> eventrepo
    eventimageservice --> eventimagerepo
    eventimageservice --> imageprocessor
    eventimageservice --> imagestorage
    eventimageservice --> eventaccess
    eventimageservice --> eventresponsemapper
    eventimageservice --> eventimageorder
    eventaccess -.->|"VenueSummaryProvider"| venueservice
    eventresponsemapper -.->|"VenueSummaryProvider"| venueservice
    eventresponsemapper --> mediaurlbuilder
    eventrepo --> evententity
    eventimagerepo --> eventimageentity
    eventimageentity --> evententity
    eventgenre --> evententity
    eventgenre --> genreentity
    imageprocessor --> exiforientation

    venuec --> venueprofileservice
    venuec --> venueimageservice
    venuec --> dtovenue
    venueservice --> venueprofileservice
    venueprofileservice --> venrepo
    venueprofileservice --> venuemapper
    venueimageservice --> venrepo
    venueimageservice --> venimgrepo
    venueimageservice --> imageprocessor
    venueimageservice --> imagestorage
    venueimageservice --> venuemapper
    venrepo --> venprofile
    venimgrepo --> venimage
    venimage --> venprofile

    cityc --> cityservice
    cityservice --> cityrepo
    cityrepo --> cityentity

    genrec --> genreservice
    genreservice --> genrerepo
    genrerepo --> genreentity

    mailservice --> smtpservice
    mailservice --> deliveryoutcome
    smtpservice --> mailcomposer

    exhandler --> errorfactory
    errorfactory --> errresponse
    exhandler --> validationformatter
    exhandler --> errmsgs

    classDef securityfill fill:#fde,stroke:#a35
    class securityfill secconfig,corsconfig,jwtfilter,jwtservice,jwtclaimtimes,authservice,credentialsverifier,authuser
```

Detail: [diagrams/components.md](diagrams/components.md).

### 4. Data model (ERD)

```mermaid
erDiagram
    USERS ||--o{ VENUE_PROFILES : "owns"
    USERS ||--o{ EMAIL_VERIFICATION_TOKENS : "requested"
    USERS |o--o{ CONTACT_MESSAGES : "optional author"
    VENUE_PROFILES ||--o{ VENUE_IMAGES : "has"
    VENUE_PROFILES ||--o{ EVENTS : "hosts"
    CITIES ||--o{ EVENTS : "located in"
    EVENTS ||--o{ EVENT_GENRES : "tagged with"
    EVENTS ||--o{ EVENT_IMAGES : "has"
    GENRES ||--o{ EVENT_GENRES : "applied to"

    USERS {
        bigint id PK
        varchar email UK
        varchar name
        varchar password_hash
        varchar role
        timestamp created_at
        timestamp verified_at
    }

    VENUE_PROFILES {
        bigint id PK
        bigint user_id FK
        varchar venue_name
        varchar venue_type
        timestamp created_at
        timestamp updated_at
    }

    VENUE_IMAGES {
        bigint id PK
        bigint venue_id FK
        varchar object_key
        smallint position
        int width
        int height
    }

    EMAIL_VERIFICATION_TOKENS {
        bigint id PK
        bigint user_id FK
        varchar token_hash UK
        timestamp expires_at
        timestamp used_at
    }

    CONTACT_MESSAGES {
        bigint id PK
        bigint user_id FK
        varchar category
        varchar status
        timestamp created_at
    }

    CITIES {
        bigint id PK
        varchar name UK
    }

    GENRES {
        bigint id PK
        varchar name UK
    }

    EVENTS {
        bigint id PK
        bigint venue_profile_id FK
        varchar title
        text description
        timestamp event_date
        bigint city_id FK
    }

    EVENT_GENRES {
        bigint id PK
        bigint event_id FK
        bigint genre_id FK
        int position
    }

    EVENT_IMAGES {
        bigint id PK
        bigint event_id FK
        varchar object_key
        smallint position
        int width
        int height
    }
```

Detail, constraints and seed data: [diagrams/data-model.md](diagrams/data-model.md).

### 5. Deployment and runtime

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

Detail: [diagrams/deployment.md](diagrams/deployment.md).

### 6. Frontend route and data flow

```mermaid
flowchart TB
    main["main.jsx<br/>RouterProvider"] --> router["router.jsx<br/>createBrowserRouter"]
    router --> app["App.jsx root layout<br/>QueryProvider + AuthProvider + Navbar + Outlet + BackToTop + ScrollRestoration"]

    app --> home["/ Home.jsx<br/>hero, filter chips, feed, pager"]
    app --> login["/login Login.jsx"]
    app --> register["/register Register.jsx"]
    app --> detail["/events/:id EventDetail.jsx<br/>stub"]
    app --> guard{"RequireAuth<br/>isAuthenticated?"}
    guard -->|"yes"| create["/events/new CreateEvent.jsx<br/>stub"]
    guard -->|"no"| login

    subgraph data["Data layer"]
        authp["AuthProvider.jsx<br/>token in localStorage"]
        queryp["QueryProvider.jsx<br/>QueryClient, staleTime 30s, retry 1"]
        api["services/api.js<br/>sole fetch() caller"]
    end

    subgraph hooks["Hooks"]
        useevents["useEvents"]
        usefilters["useEventFilters"]
        usecities["useCities"]
    end

    home --> useevents
    home --> usefilters
    useevents --> api
    usefilters --> api
    usecities --> api
    login --> authp
    register --> authp
    create --> authp
    create --> api
    authp --> api
    useevents -.->|"useQuery"| queryp
    usefilters -.->|"useQuery"| queryp

    api -->|"GET /api/events"| backend["Spring Boot API :8080"]
    api -->|"GET /api/events/filters"| backend
    api -->|"POST /api/auth/*"| backend
    api -->|"POST /api/events + Bearer token"| backend
```

Detail: [diagrams/frontend.md](diagrams/frontend.md).

## Key decisions and trade-offs

- **Stateless JWT auth over server sessions.** `SecurityConfig` sets
  `SessionCreationPolicy.STATELESS` and disables CSRF (`config/SecurityConfig.java:49-58`).
  Trade-off: horizontal scalability and a clean API for the SPA, but the token cannot be revoked
  before expiry; rotating `app.jwt.secret` invalidates all tokens
  (`application.properties:12-16`).
- **H2 in dev, PostgreSQL 18.6 in prod.** Chosen because Postgres/Docker were unavailable in the
  dev environment; H2 needs zero setup and still exercises JPA (`TECHNOLOGIES.md`, "Decision: H2
  for development").
  Trade-off: dialect differences and different `ddl-auto` behaviour between profiles. PostgreSQL
  18.6 now runs in production on the same VPS as the API (`src/docs/deployment.md:189-218`).
- **Flyway migrations in prod, Hibernate-generated schema in dev.** Flyway applies
  `V1__baseline.sql` + `V2__seed_reference_data.sql` on boot and Hibernate then only validates;
  dev disables Flyway and keeps `create-drop` + `import.sql`
  (`db/migration/`, `application-dev.properties:10-11`, `application-prod.properties:6`).
  Trade-off: a repeatable, fix-forward schema history (`src/docs/deployment.md:333-346`), but
  `V1__baseline.sql` must track the entities or `validate` fails the boot, and the two profiles
  evolve the schema by different mechanisms.
- **Single VPS behind nginx, Tomcat on loopback.** nginx terminates Let's Encrypt TLS and proxies
  to `127.0.0.1:8080`; `forward-headers-strategy=framework` honours `X-Forwarded-*`
  (`application-prod.properties:11-12`). Trade-off: minimal public attack surface and a cheap
  single-box deploy, but one host is one failure domain and releases are restart-with-rollback
  (`src/docs/deployment.md:333-346`).
- **REST Docs generated from tests.** The API contract is produced by integration tests, so it
  cannot silently drift (`src/docs/API.md:3-5`, `build.gradle:57,66,71-85`). Trade-off: docs only cover
  what tests document, and the Gradle build is heavier.
- **Single composable feed filter.** `EventFilter` turns optional fields into
  `PredicateSpecification`s rather than adding query methods/endpoints
  (`event/EventFilter.java:10-22,34-46`). Trade-off: filters share one endpoint and are easy to
  extend.
- **CORS allow-list, credentials disabled.** Explicit origins with `allowCredentials(false)` to
  avoid the wildcard+credentials hazard (`config/CorsConfig.java:29-63`). Trade-off: the
  production origin is injected per environment (`CORS_ALLOWED_ORIGINS`) while the committed
  default stays the Vite dev origin (`application.properties:19-24`).

## Drift and gaps found

Facts in the repo that contradict other docs, or documented-but-missing / present-but-undocumented
items. Reported, not fixed.

### Resolved since the last verification

- **Production schema management gap — resolved.** Flyway is now a dependency and
  `V1__baseline.sql` + `V2__seed_reference_data.sql` manage the prod schema; dev keeps Hibernate
  `create-drop` + `import.sql` with Flyway disabled (`build.gradle:42,50`,
  `src/main/resources/db/migration/`, `application-dev.properties:10-11`,
  `application-prod.properties:6`).
- **Observability and prod hardening — live.** Actuator exposes only `health`, permitted publicly
  (`build.gradle:36`, `application.properties:5-6`, `config/SecurityConfig.java:166-172`); prod binds
  Tomcat to loopback behind nginx with forward headers
  (`application-prod.properties:11-12`); the JAR is `diwakae.jar` under systemd
  (`build.gradle:87-89`).

### Open gaps

- **`suggestion.md` is stale against the current code.** It claims CORS is not implemented
  (`suggestion.md:9-11`), that the "upcoming" filter is missing (`suggestion.md:35-37`), that
  pagination size is unbounded (`suggestion.md:33-34`), that the principal is fragile/re-queried
  (`suggestion.md:25-27`), and that there is no generic 500 handler (`suggestion.md:44-47`). All
  of these are now implemented: `CorsConfig.corsConfigurationSource`,
  `EventFilter.upcomingPredicate` + `upcoming=true` default, `EventPageRequest` enforcing `1..100` (sizes outside that range are rejected with `400`, not clamped),
  the `AuthenticatedUser` typed principal via `@AuthenticationPrincipal`, and
  `GlobalExceptionHandler.handleUnhandled`.
- **Frontend `README.md` says "React 18"** (`diwakae.ui/README.md:9`) but the installed and
  documented version is React 19.3.0 (`diwakae.ui/docs/TECHNOLOGIES.md:12`,
  `diwakae.ui/package.json:16`).
- **`CreateEvent.jsx` and `EventDetail.jsx` are stubs** (`diwakae.ui/src/pages/CreateEvent.jsx:1-9`,
  `EventDetail.jsx:1-9`) while the backend endpoints and the router routes exist. The write path is
  implemented server-side and tested, but has no working UI.
- **`mvp1-specification.md` is a plan, not the code.** It names the package `com.eventapp`
  (`mvp1-specification.md:52-69`) while the code is under `co.za.diwakae`; it also predates the
  `genres`/`event_genres` model, which is beyond spec.
- **`application.properties` still carries a pre-go-live TODO.** The comment says the production
  frontend origin is "still to be supplied", although production is live and the origin is injected
  through `CORS_ALLOWED_ORIGINS` (`application.properties:19-24`). The code works; the comment is
  stale.
- **`src/docs/deployment.md` still reads as a plan.** Its section 9 says "Recommended defaults;
  confirm or change before executing" and Phase 0 says the repo changes are a mandatory pre-flight
  (`src/docs/deployment.md:71-80,427-436`), while the deployment they describe is now live. It
  remains the canonical ops source.
- **Duplicated technology docs — resolved.** The root `TECHNOLOGIES.md` duplicate was deleted;
  `src/docs/TECHNOLOGIES.md` is now the single backend stack doc, and the frontend keeps its own
  `diwakae.ui/docs/TECHNOLOGIES.md`.
- **Database backups are not installed yet — TODO.** The daily `pg_dump -Fc` cron with 14-day
  retention is documented in `src/docs/deployment.md` Phase 4 (`src/docs/deployment.md:208-218`),
  but the go-live checklist item is still unchecked (`src/docs/deployment.md:388`). Neither the
  cron, the weekly offsite copy, nor a tested restore exists on the live server, so there is
  currently no recovery point beyond the database itself.

## Verification

- Mermaid source validated with a local validator script that lives outside the repository (in the
  maintainer's opencode config): `node <opencode-config>/scripts/validate-mermaid.mjs
  src/docs/architecture` → `checked 16 diagram(s), 0 failed`.
- Last verified against backend commit `b41c340` (branch `master`, 2026-10-17); the
  `src/docs/architecture/` files were committed in `3c702af`. The deployment is live and production
  PostgreSQL 18.6 was confirmed on 2026-10-17. The PostgreSQL 18.6 note in `src/docs/deployment.md`
  is uncommitted, so the deployment line citations in these docs were resolved against the
  working-tree content.
- The frontend flow diagram carries over unchanged from the previous verification (frontend commit
  `35e4cca`, branch `main`, 2026-10-05).

## Official documentation consulted

- Spring Boot 4.1.1 — <https://docs.spring.io/spring-boot/4.1.1/index.html>
- Spring Boot Actuator endpoints (health exposure, `management.endpoints.web.exposure.include`) — <https://docs.spring.io/spring-boot/4.1.1/reference/actuator/endpoints.html>
- Spring Boot database initialization and Flyway auto-configuration — <https://docs.spring.io/spring-boot/4.1.1/how-to/data-initialization.html>
- Spring Boot embedded web server (`server.address`, `server.forward-headers-strategy`) — <https://docs.spring.io/spring-boot/4.1.1/how-to/webserver.html>
- Flyway schema history table (default `flyway_schema_history`) — <https://documentation.red-gate.com/flyway/flyway-concepts/migrations/flyway-schema-history-table>
- Spring Security servlet architecture (7.1 line: `addFilterBefore`, disabling a filter bean's
  container registration) — <https://docs.spring.io/spring-security/reference/servlet/architecture.html>
- Spring Security CORS — <https://docs.spring.io/spring-security/reference/servlet/integrations/cors.html>
- Spring Security authorize HTTP requests — <https://docs.spring.io/spring-security/reference/servlet/authorization/authorize-http-requests.html>
- Spring REST Docs — <https://docs.spring.io/spring-restdocs/docs/current/reference/html5/>
- JJWT (JSON Web Token for Java) — <https://github.com/jwtk/jjwt>
- React 19 — <https://react.dev/reference/react>
- React Router 6.30.6 — <https://reactrouter.com/en/6.30.6>
- TanStack Query v5 — <https://tanstack.com/query/latest/docs/framework/react/overview>
- Vite — <https://vite.dev/guide/>
