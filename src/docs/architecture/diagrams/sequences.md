# Sequence diagrams

Primary end-to-end flows, with guards, validation and failure branches. File names in the
messages are the concrete classes involved.

## 1. Public event feed read path

The default Home load: two public calls, no token required.

```mermaid
sequenceDiagram
    autonumber
    participant Home as "Home.jsx"
    participant Hook as "useEvents / useEventFilters"
    participant API as "services/api.js"
    participant Filter as "JwtAuthenticationFilter"
    participant Security as "SecurityConfig"
    participant EventCtl as "EventController"
    participant EventSvc as "EventService"
    participant Spec as "EventFilter"
    participant Repo as "EventRepository"
    participant DB as "H2 / PostgreSQL"

    Home->>Hook: render with page, size, cityId, genreId
    Hook->>API: getEvents(page, size, { cityId, genreId })
    API->>Filter: GET /api/events?page=...&size=...
    Note over Filter: no Authorization header, so SecurityContext stays empty
    Filter->>Security: continue filter chain
    Security-->>EventCtl: GET /api/events is permitAll
    EventCtl->>EventSvc: getEvents(page, size, EventFilter)
    EventSvc->>EventSvc: validate page >= 0 and size 1..100, else 400
    EventSvc->>Spec: toSpecification()
    Spec-->>EventSvc: city / genre / upcoming predicates
    EventSvc->>Repo: findAll(spec, PageRequest sorted by eventDate ASC)
    Repo->>DB: SELECT with @EntityGraph venue, city
    DB-->>Repo: rows
    Repo-->>EventSvc: Page<Event>
    EventSvc->>EventSvc: toResponse, normalize dates to SAST +02:00
    EventSvc-->>EventCtl: Page<EventResponse>
    EventCtl-->>API: 200 JSON
    API-->>Hook: parsed Page body
    Hook-->>Home: data, loading, error, isFetching
    Home->>Home: render cards, pagination and filter note

    Note over Home,API: In parallel, useEventFilters calls GET /api/events/filters for genres, cities and date range.
```

Failure branches:

| Case | Where | Result |
|---|---|---|
| Unknown path | `GlobalExceptionHandler.handleNoResourceFound` | `404` with `Not found` (`common/exception/GlobalExceptionHandler.java:53-56`) |
| Unhandled error | `GlobalExceptionHandler.handleUnhandled` | `500` with generic `Internal server error`; detail logged only (`common/exception/GlobalExceptionHandler.java:58-62`) |
| Filter fetch fails | `Home.jsx` | Chips fall back to all-cities/all-nights note; feed still loads (`diwakae.ui/src/pages/Home.jsx:158-160`) |

## 2. Registration and login (write / credential path)

Register and login are the only public writes. Both return a JWT in `AuthResponse.token`.

```mermaid
sequenceDiagram
    autonumber
    participant Page as "Register.jsx / Login.jsx"
    participant Auth as "AuthProvider.jsx"
    participant API as "services/api.js"
    participant Security as "SecurityConfig"
    participant AuthCtl as "AuthController"
    participant AuthSvc as "AuthService"
    participant Users as "UserRepository"
    participant Enc as "PasswordEncoder BCrypt"
    participant Jwt as "JwtService"
    participant LS as "localStorage"

    Page->>Auth: register(payload) or login(payload)
    Auth->>API: POST /api/auth/register or /login
    API->>Security: JSON body
    Security-->>AuthCtl: /api/auth/** is permitAll
    AuthCtl->>AuthCtl: @Valid bean validation on request DTO

    alt Register
        AuthCtl->>AuthSvc: register(RegisterRequest)
        AuthSvc->>Users: existsByEmail(email)
        alt email already used
            Users-->>AuthSvc: true
            AuthSvc-->>AuthCtl: ResponseStatusException 409 Email already registered
        else new email
            AuthSvc->>Enc: encode(password)
            AuthSvc->>Users: save(User with role, createdAt)
            Users-->>AuthSvc: saved User
        end
    else Login
        AuthCtl->>AuthSvc: login(LoginRequest)
        AuthSvc->>Users: findByEmail(email)
        alt user missing or password mismatch
            AuthSvc-->>AuthCtl: BadCredentialsException
        end
    else Validation or JSON failure
        AuthCtl-->>Page: 400 via GlobalExceptionHandler
    end

    AuthSvc->>Jwt: generateToken(user)
    Jwt-->>AuthSvc: HS256 token, sub=email, role, uid
    AuthSvc-->>AuthCtl: AuthResponse(token)
    AuthCtl-->>API: 200 { token }
    API-->>Auth: return token
    Auth->>LS: localStorage.setItem('token', token)
    Auth-->>Page: isAuthenticated becomes true, navigate to /
```

Guards and error mapping:

| Failure | Handler | Status / body |
|---|---|---|
| Invalid registration fields | `handleValidation` | `400`, message joins `field: message` (`GlobalExceptionHandler.java:25-31`) |
| Malformed JSON | `handleMalformedRequest` | `400`, `Malformed request body` |
| Bad credentials | `handleBadCredentials` | `401`, `Invalid credentials` — note the service throws `BadCredentialsException("Invalid email or password")` but the handler maps it to the constant (`auth/AuthService.java:50,53`, `common/ErrorMessages.java:7`) |
| Email already registered | `handleResponseStatus` | `409`, `Email already registered` |

The JWT claims are `sub` = email, `role`, and `uid`; `uid` is the typed principal's id
(`auth/JwtService.java:34-41`, `auth/JwtClaim.java:8-10`).

## 3. Create event (authenticated + role-guarded write)

`CreateEvent.jsx` is currently a stub (`diwakae.ui/src/pages/CreateEvent.jsx:1-9`), but the
backend path below is fully implemented and documented by `EventControllerIntegrationTest`.

```mermaid
sequenceDiagram
    autonumber
    participant Venue as "Venue browser"
    participant Route as "RequireAuth / CreateEvent"
    participant API as "services/api.js"
    participant Filter as "JwtAuthenticationFilter"
    participant Jwt as "JwtService"
    participant Security as "SecurityConfig"
    participant EventCtl as "EventController"
    participant EventSvc as "EventService"
    participant Repo as "EventRepository"
    participant DB as "H2 / PostgreSQL"

    Venue->>Route: open /events/new
    Route->>Route: RequireAuth checks isAuthenticated from AuthProvider
    Note over Route: not authenticated -> Navigate to /login
    Route->>API: createEvent(payload, token)
    API->>Filter: POST /api/events with Authorization: Bearer token
    Filter->>Jwt: parse(token)
    alt token valid
        Jwt-->>Filter: AuthenticatedUser(id, email, role)
        Filter->>Security: set Authentication with ROLE_<role>
    else token invalid/expired/missing claims
        Jwt-->>Filter: Optional.empty, no authentication set
    end

    alt not authenticated
        Security-->>Venue: 401 empty body
    else authenticated but not VENUE
        Security-->>Venue: 403 empty body
    else role VENUE
        Security-->>EventCtl: allow
        EventCtl->>EventCtl: @Valid EventRequest, @AuthenticationPrincipal AuthenticatedUser
        EventCtl->>EventSvc: createEvent(request, venue.id())
        EventSvc->>EventSvc: resolveGenres: non-empty, max 3, no duplicates, all exist
        EventSvc->>EventSvc: cityById(cityId), venueById(venueId)
        EventSvc->>EventSvc: build Event + EventGenre links with position 1..n
        EventSvc->>EventSvc: normalize eventDate to SAST +02:00
        EventSvc->>Repo: save(event) cascade ALL
        Repo->>DB: INSERT events, INSERT event_genres
        DB-->>Repo: persisted ids
        EventSvc-->>EventCtl: EventResponse
        EventCtl-->>API: 200 JSON
    end
```

Validation performed by `EventRequest` before the service runs: `title` not blank, `eventDate`
and `cityId` not null, `genreIds` at least 1 and at most 3 (`event/dto/EventRequest.java:11-18`).
`EventService` repeats the genre rules as defence-in-depth and rejects unknown city/genre ids with
`400` (`event/EventService.java:115-146`).

Spring Security rejects requests before the controller, so the `401`/`403` bodies are empty;
handled exceptions instead return the standard `ErrorResponse` JSON (`src/docs/asciidoc/index.adoc:24-25`).

## 4. Health probe (operational liveness)

Called by the nginx reverse proxy and external uptime monitoring; no token, no database write.

```mermaid
sequenceDiagram
    autonumber
    participant Monitor as "External uptime monitor"
    participant Nginx as "nginx :443"
    participant Security as "SecurityConfig"
    participant Actuator as "Actuator health endpoint"

    Monitor->>Nginx: GET /actuator/health over HTTPS
    Nginx->>Security: proxy_pass to 127.0.0.1:8080, no Authorization header
    Security-->>Actuator: GET /actuator/health is permitAll
    Actuator-->>Nginx: 200 {"status":"UP"}
    Nginx-->>Monitor: 200 {"status":"UP"}
    Note over Monitor,Actuator: Any status other than 2xx/UP is what the monitor alerts on. Only the health endpoint is exposed (management.endpoints.web.exposure.include=health).
```

Failure branches:

| Case | Where | Result |
|---|---|---|
| Endpoint not exposed | `application.properties:5-6` | `/actuator/health` returns `404` once `health` is removed from the exposure list |
| Security rule changed | `SecurityConfig.java:43` | The fallthrough `anyRequest().authenticated()` answers `401` to the unauthenticated probe |
| Application down or unhealthy | nginx / monitor | nginx proxy fails, or the endpoint answers a non-`UP` status; the uptime monitor alerts |

The health response contract (`status`, `groups`), including the `200`/`UP` case, is pinned by
`config/HealthEndpointIntegrationTest.java:45-54` and rendered in `src/docs/asciidoc/index.adoc:70-82`.
