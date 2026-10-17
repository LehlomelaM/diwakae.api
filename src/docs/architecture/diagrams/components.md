# Backend component diagram (C4 level 3)

Internal building blocks of the Spring Boot API, grouped by package under
`co.za.diwakae`. Arrows show source-level dependencies (constructor injection, imports, annotations).
The health endpoint at the bottom is provided by Spring Boot Actuator, not by project code; the
security rules for it live in `SecurityConfig`.

```mermaid
flowchart TB
    subgraph web["HTTP layer - Spring MVC controllers"]
        authc["AuthController<br/>/api/auth"]
        eventc["EventController<br/>/api/events"]
        cityc["CityController<br/>/api/cities"]
        genrec["GenreController<br/>/api/genres"]
    end

    subgraph security["config + auth - security"]
        secconfig["SecurityConfig<br/>filter chain, CORS, BCrypt, route rules"]
        jwtfilter["JwtAuthenticationFilter<br/>OncePerRequestFilter, parses Bearer token"]
        jwtservice["JwtService<br/>sign and verify HS256 tokens"]
        authservice["AuthService<br/>register, login"]
        authuser["AuthenticatedUser<br/>typed principal record"]
        dtoauth["dto<br/>RegisterRequest, LoginRequest, AuthResponse"]
    end

    subgraph event["event"]
        eventservice["EventService<br/>create, paged feed, filters"]
        eventfilter["EventFilter<br/>PredicateSpecification composition"]
        eventrepo["EventRepository<br/>JpaRepository + JpaSpecificationExecutor"]
        evententity["Event<br/>entity"]
        eventgenre["EventGenre<br/>join entity with position"]
        dtoevent["dto<br/>EventRequest, EventResponse, EventGenreResponse, EventFiltersResponse, EventDateRangeResponse"]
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

    subgraph user["user"]
        userentity["User<br/>entity"]
        userrepo["UserRepository"]
        role["Role<br/>VENUE, USER"]
    end

    subgraph common["common"]
        exhandler["GlobalExceptionHandler<br/>@RestControllerAdvice"]
        errresponse["ErrorResponse<br/>timestamp, status, error, message"]
        errmsgs["ErrorMessages<br/>shared constants"]
    end

    health["Actuator health endpoint<br/>GET /actuator/health"]

    authc --> authservice
    authservice --> userrepo
    authservice --> jwtservice
    authservice --> dtoauth

    secconfig --> jwtfilter
    secconfig -.->|"permit / hasRole(VENUE)"| authc
    secconfig -.->|"permit public reads"| eventc
    secconfig -.->|"permit GET /actuator/health"| health
    jwtfilter --> jwtservice
    jwtservice --> authuser
    authuser --> role

    eventc --> eventservice
    eventc --> authuser
    eventc --> dtoevent
    eventservice --> eventrepo
    eventservice --> eventfilter
    eventservice --> evententity
    eventservice --> eventgenre
    eventservice --> userrepo
    eventservice --> cityservice
    eventservice --> genreservice
    eventrepo --> evententity
    eventgenre --> evententity
    eventgenre --> genreentity

    cityc --> cityservice
    cityservice --> cityrepo
    cityrepo --> cityentity

    genrec --> genreservice
    genreservice --> genrerepo
    genrerepo --> genreentity

    userrepo --> userentity
    userentity --> role

    exhandler --> errresponse
    exhandler --> errmsgs

    classDef securityfill fill:#fde,stroke:#a35
    class securityfill secconfig,jwtfilter,jwtservice,authservice,authuser
```

## Responsibilities

| Package | Responsibility | Key evidence |
|---|---|---|
| `config` | One stateless `SecurityFilterChain`: CORS, CSRF off, H2 console framing, public route rules including `GET /actuator/health`, 401/403 handlers, `BCryptPasswordEncoder` | `config/SecurityConfig.java:26-104` (CORS builder `83-99`) |
| `auth` | Register/login issuing JWTs; per-request bearer-token parsing into a typed principal | `auth/AuthService.java:30-57`, `auth/JwtService.java:32-71`, `auth/JwtAuthenticationFilter.java:27-46` |
| `event` | Create events with ordered genres; paged, filterable public feed; combined filter payload | `event/EventService.java`, `event/EventFilter.java`, `event/EventController.java` |
| `city` | Read-only, name-sorted city list | `city/CityService.java:19-24` |
| `genre` | Read-only, name-sorted genre list | `genre/GenreService.java:19-24` |
| `user` | `User` entity, repository and the `Role` enum whose `getAuthority()` yields `ROLE_VENUE` / `ROLE_USER` | `user/Role.java:7-9` |
| `common` | Standard JSON error shape and global exception mapping | `common/exception/GlobalExceptionHandler.java`, `common/dto/ErrorResponse.java` |

## Notes

- `EventFilter` is the single composable feed filter: each optional field becomes a
  `PredicateSpecification` and they are combined with `PredicateSpecification.allOf`
  (`event/EventFilter.java:34-46`). Adding a filter is a field plus a predicate, not a new query
  method.
- `EventRepository.findAll(Specification, Pageable)` is overridden with an `@EntityGraph` for
  `venue` and `city` to avoid N+1 lazy loads on the feed (`event/EventRepository.java:15-17`).
- Security is stateless: no `UserDetailsService`, no HTTP session; the JWT filter sets the
  `SecurityContext` directly (`config/SecurityConfig.java:31`, `auth/JwtAuthenticationFilter.java:35-41`).
- `GET /actuator/health` is the only actuator endpoint exposed
  (`application.properties:5-6`) and is permitted without authentication for nginx and external
  uptime probes (`config/SecurityConfig.java:40-42`); its contract is pinned by
  `config/HealthEndpointIntegrationTest.java:45-54`.
