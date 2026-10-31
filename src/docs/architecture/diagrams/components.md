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
        venuec["VenueController<br/>/api/venues"]
        venueeventsc["VenueEventsController<br/>/api/venues/{venueId}/events"]
        cityc["CityController<br/>/api/cities"]
        genrec["GenreController<br/>/api/genres"]
        contactc["ContactController<br/>/api/contact"]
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

    subgraph contact["contact"]
        contactservice["ContactService<br/>rate limit, persist, after-commit mail"]
        contactratelimiter["ContactRateLimiter<br/>per-IP fixed window"]
        contactrepo["ContactMessageRepository"]
        contactentity["ContactMessage<br/>entity"]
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
    secconfig -.->|"permit POST /api/contact"| contactc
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

    contactc --> contactservice
    contactservice --> contactratelimiter
    contactservice --> contactrepo
    contactservice --> mailservice
    contactrepo --> contactentity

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

## Responsibilities

| Package | Responsibility | Key evidence |
|---|---|---|
| `config` | One stateless `SecurityFilterChain` with path-scoped headers, route rules, status-only 401/403 handlers and `BCryptPasswordEncoder`; a separate `CorsConfig` owns the origin allow-list | `config/SecurityConfig.java:39-190` (headers `69-77`, rules `95-172`), `config/CorsConfig.java:26-64` |
| `auth` | Register/verify/resend/login orchestration, credential outcomes, JWT signing/verification and per-request bearer parsing into a typed principal | `auth/AuthService.java:31-128`, `auth/CredentialsVerifier.java:24-55`, `auth/JwtService.java:21-132`, `auth/JwtAuthenticationFilter.java:25-74`, `auth/JwtClaimTimes.java:17-31` |
| `event` | Create/patch/delete/detail event rows; paged feed and venue-page feed; validated paging and image order; ownership checks; response mapping; event images | `event/EventService.java:33-236`, `event/EventFeedService.java:23-83`, `event/EventImageService.java:37-250`, `event/EventAccess.java:16-59`, `event/EventResponseMapper.java:31-151`, `event/EventPageRequest.java:13-32`, `event/EventImageOrder.java:16-50` |
| `event.image` | Shared decode/orientation/resize/encode pipeline and local variant storage, used by event and venue images | `event/image/ImageProcessor.java:45-254`, `event/image/ExifOrientation.java:15-107`, `event/image/ImageStorage.java`, `event/image/LocalImageStorage.java` |
| `venue` | Venue-page profile lifecycle, image lifecycle and response mapping; a thin `VenueService` adapter exposes the event feed's `VenueSummaryProvider` seam | `venue/VenueService.java:18-37`, `venue/VenueProfileService.java:29-187`, `venue/VenueImageService.java:38-281`, `venue/VenueResponseMapper.java:22-85` |
| `user` | `User` entity, repository, `Role` enum, and the published account seam (`findByEmail`, `findById`, `register`, `markVerified`, `authenticate`) | `user/UserAccountService.java:33-132`, `user/Role.java:3-10` |
| `city` | Read-only, name-sorted city list | `city/CityService.java:19-24` |
| `genre` | Read-only, name-sorted genre list | `genre/GenreService.java:19-24` |
| `contact` | Public contact form: per-IP rate limiting, persistence, and site-inbox mail handed off after the transaction commits | `contact/ContactService.java:25-131`, `contact/ContactRateLimiter.java:23-99` |
| `mail` | `MailService` returns `DeliveryOutcome`; `SmtpMailService` prepares and hands off, `MailMessageComposer` owns message shape | `mail/MailService.java:19-44`, `mail/SmtpMailService.java:41-177`, `mail/MailMessageComposer.java:21-71`, `mail/DeliveryOutcome.java:11-21` |
| `common` | Standard JSON error shape and global exception mapping, split into body construction and validation-message rendering | `common/exception/GlobalExceptionHandler.java:40-179`, `common/exception/ErrorResponseFactory.java:19-49`, `common/exception/ValidationErrorFormatter.java:15-30`, `common/dto/ErrorResponse.java` |

## Notes

- `EventFilter` is the single composable feed filter: each optional field becomes a
  `PredicateSpecification` and they are combined with `PredicateSpecification.allOf`
  (`event/EventFilter.java:34-46`). Adding a filter is a field plus a predicate, not a new query
  method.
- `EventRepository.findAll(Specification, Pageable)` is overridden with an `@EntityGraph` for
  `city` to avoid an N+1 lazy load on the feed; venue names come from one batched
  `VenueSummaryProvider` lookup per page (`event/EventRepository.java:19-21`,
  `event/EventResponseMapper.java:125-142`).
- Ownership is not a main-service concern: `EventAccess` asks the venue feature through the optional
  `VenueSummaryProvider` seam and fails closed without one. Image endpoints answer `403` for another
  account's event, while `PATCH`/`DELETE` answer `404` so an id cannot be probed
  (`event/EventAccess.java:26-45`).
- Event-image upload is split into three phases: a read-only capacity/ownership check, image
  processing and disk writes outside any transaction, then a short locked row insert. Files written
  by phase two are deleted best-effort if phase three fails
  (`event/EventImageService.java:72-89,143-174`).
- `VenueService` is deliberately a thin adapter: it implements `VenueSummaryProvider` and delegates
  to `VenueProfileService`, so the event feed never reaches into venue entities or repositories
  (`venue/VenueService.java:18-37`).
- Security is stateless: no `UserDetailsService`, no HTTP session; the JWT filter sets the
  `SecurityContext` directly and accepts a case-insensitive `Bearer` scheme
  (`config/SecurityConfig.java:49-58`, `auth/JwtAuthenticationFilter.java:38-65`).
- The CORS source is a `UrlBasedCorsConfigurationSource` bean, which Spring Security picks up for
  `.cors(Customizer.withDefaults())`; no `CorsFilter` servlet bean is registered
  (`config/CorsConfig.java:29-63`, `config/SecurityConfig.java:50`).
- `GET /actuator/health` is the only actuator endpoint exposed
  (`application.properties:5-6`) and is permitted without authentication for nginx and external
  uptime probes (`config/SecurityConfig.java:166-172`); its contract is pinned by
  `config/HealthEndpointIntegrationTest.java:45-54`.
