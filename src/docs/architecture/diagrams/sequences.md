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
    participant EventFeedSvc as "EventFeedService"
    participant PageReq as "EventPageRequest"
    participant Spec as "EventFilter"
    participant Mapper as "EventResponseMapper"
    participant Repo as "EventRepository"
    participant DB as "H2 / PostgreSQL"

    Home->>Hook: render with page, size, cityId, genreId
    Hook->>API: getEvents(page, size, { cityId, genreId })
    API->>Filter: GET /api/events?page=...&size=...
    Note over Filter: no Authorization header, so SecurityContext stays empty
    Filter->>Security: continue filter chain
    Security-->>EventCtl: GET /api/events is permitAll
    EventCtl->>EventFeedSvc: getEvents(page, size, EventFilter)
    EventFeedSvc->>PageReq: new EventPageRequest(page, size)
    PageReq-->>EventFeedSvc: validated Pageable, eventDate ASC; invalid is 400
    EventFeedSvc->>Spec: toSpecification()
    Spec-->>EventFeedSvc: city / genre / upcoming predicates
    EventFeedSvc->>Repo: findAll(spec, Pageable)
    Repo->>DB: SELECT with @EntityGraph city
    DB-->>Repo: rows
    Repo-->>EventFeedSvc: Page<Event>
    EventFeedSvc->>Mapper: toPage(events)
    Mapper->>Mapper: one venue-summary lookup per page, dates to SAST +02:00
    Mapper-->>EventFeedSvc: Page<EventResponse>
    EventFeedSvc-->>EventCtl: Page<EventResponse>
    EventCtl-->>API: 200 JSON
    API-->>Hook: parsed Page body
    Hook-->>Home: data, loading, error, isFetching
    Home->>Home: render cards, pagination and filter note

    Note over Home,API: In parallel, useEventFilters calls GET /api/events/filters for genres, cities and date range.
```

Failure branches:

| Case | Where | Result |
|---|---|---|
| Unknown path | `GlobalExceptionHandler.handleNoResourceFound` | `404` with `Not found` (`common/exception/GlobalExceptionHandler.java:169-172`) |
| Unhandled error | `GlobalExceptionHandler.handleUnhandled` | `500` with generic `Internal server error`; detail logged only (`common/exception/GlobalExceptionHandler.java:174-178`) |
| Filter fetch fails | `Home.jsx` | Chips fall back to all-cities/all-nights note; feed still loads (`diwakae.ui/src/pages/Home.jsx:158-160`) |

## 2. Registration, verification and login (account / credential path)

Registration creates an unverified account and mails a verification link. A JWT is issued by
`POST /api/auth/verify` or by `POST /api/auth/login` for an already-verified account.

```mermaid
sequenceDiagram
    autonumber
    participant Page as "Register.jsx / Login.jsx"
    participant Auth as "AuthProvider.jsx"
    participant API as "services/api.js"
    participant Security as "SecurityConfig"
    participant AuthCtl as "AuthController"
    participant AuthSvc as "AuthService"
    participant Cred as "CredentialsVerifier"
    participant Accounts as "UserAccountService"
    participant Users as "UserRepository"
    participant Enc as "PasswordEncoder BCrypt"
    participant Mail as "MailService"
    participant Jwt as "JwtService"
    participant LS as "localStorage"

    Page->>Auth: register(payload) or login(payload)
    Auth->>API: POST /api/auth/register or /login
    API->>Security: JSON body
    Security-->>AuthCtl: /api/auth/** is permitAll
    AuthCtl->>AuthCtl: @Valid bean validation on request DTO

    alt Register
        AuthCtl->>AuthSvc: register(RegisterRequest)
        AuthSvc->>Enc: encode(password)
        AuthSvc->>Accounts: register(email, name, hash, role)
        Accounts->>Users: existsByEmail(normalized email)
        alt email already used
            Users-->>Accounts: true
            Accounts-->>AuthSvc: ConflictException 409 Email already registered
        else new email
            Accounts->>Users: save(User.createAccount(...))
            Users-->>Accounts: saved User
            Accounts-->>AuthSvc: saved User
        end
        AuthSvc->>Mail: sendVerificationEmail(link, expiresAt)
        AuthSvc-->>AuthCtl: MessageResponse
        AuthCtl-->>API: 201 { message }
    else Login
        AuthCtl->>AuthSvc: login(LoginRequest)
        AuthSvc->>Cred: verify(email, password)
        Cred->>Accounts: authenticate(email, rawPassword)
        Accounts->>Users: findByEmail(normalized email)
        alt unknown email or wrong password
            Accounts-->>Cred: Optional.empty (one hash comparison either way)
            Cred-->>AuthSvc: BadCredentialsException 401
        else correct password, unverified account
            Accounts-->>Cred: User
            Cred-->>AuthSvc: EmailNotVerifiedException 403
        end
        AuthSvc->>Jwt: generateToken(verified user)
        Jwt-->>AuthSvc: HS256 token, sub=email, role, uid
        AuthSvc-->>AuthCtl: AuthResponse(token)
        AuthCtl-->>API: 200 { token }
        API-->>Auth: return token
        Auth->>LS: localStorage.setItem('token', token)
        Auth-->>Page: isAuthenticated becomes true, navigate to /
    else Validation or JSON failure
        AuthCtl-->>Page: 400 via GlobalExceptionHandler
    end
```

Guards and error mapping:

| Failure | Handler | Status / body |
|---|---|---|
| Invalid registration fields | `handleValidation` | `400`, message joins `field: message` (`GlobalExceptionHandler.java:55-58`) |
| Malformed JSON | `handleMalformedRequest` | `400`, `Malformed request body` (`GlobalExceptionHandler.java:60-63`) |
| Bad credentials | `handleBadCredentials` | `401`, `Invalid credentials` — `CredentialsVerifier` throws `BadCredentialsException` for both an unknown email and a wrong password (`auth/CredentialsVerifier.java:41-49`, `common/ErrorMessages.java:7`) |
| Email already registered | `handleConflict` | `409`, `Email already registered` (`GlobalExceptionHandler.java:85-88`) |

The JWT claims are `sub` = email, `role`, and `uid`; `uid` is the typed principal's id
(`auth/JwtService.java:76-87`, `auth/JwtClaim.java:8-10`). `JwtClaimTimes` is the only place that
converts the `Instant` values to the `Date` type JJWT accepts (`auth/JwtClaimTimes.java:17-31`).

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
    participant Access as "EventAccess"
    participant Accounts as "UserAccountService"
    participant Mapper as "EventResponseMapper"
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
        EventSvc->>Accounts: findById(userId)
        EventSvc->>Access: requireVenueOwned(venueId, userId)
        EventSvc->>EventSvc: requireFutureDate, resolveGenres (1..3, distinct, all exist)
        EventSvc->>EventSvc: cityById(cityId), build Event + EventGenre links 1..n
        EventSvc->>EventSvc: normalize eventDate to SAST +02:00
        EventSvc->>Repo: save(event) cascade ALL
        Repo->>DB: INSERT events, INSERT event_genres
        DB-->>Repo: persisted ids
        EventSvc->>Mapper: toResponse(saved event)
        Mapper-->>EventSvc: EventResponse
        EventSvc-->>EventCtl: EventResponse
        EventCtl-->>API: 200 JSON
    end
```

Validation performed by `EventRequest` before the service runs: `title` not blank, `eventDate`
and `cityId` not null, `genreIds` at least 1 and at most 3 (`event/dto/EventRequest.java:11-18`).
`EventService` repeats the genre rules as defence-in-depth and rejects unknown city/genre ids with
`400`; venue-page ownership is checked through `EventAccess`, and the saved row is mapped by
`EventResponseMapper` (`event/EventService.java:68-86,186-215`, `event/EventAccess.java:26-31`).

Spring Security rejects requests before the controller, so the `401`/`403` bodies are empty;
handled exceptions instead return the standard `ErrorResponse` JSON
(`src/docs/asciidoc/index.adoc:24-28`).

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
| Security rule changed | `SecurityConfig.java:102` | The fallthrough `anyRequest().authenticated()` answers `401` to the unauthenticated probe |
| Application down or unhealthy | nginx / monitor | nginx proxy fails, or the endpoint answers a non-`UP` status; the uptime monitor alerts |

The health response contract (`status`, `groups`), including the `200`/`UP` case, is pinned by
`config/HealthEndpointIntegrationTest.java:45-54` and rendered in `src/docs/asciidoc/index.adoc:99-115`.
