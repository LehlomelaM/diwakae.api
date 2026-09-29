# Diwakae API

REST API for the MVP1 Event Board. Base URL: `http://localhost:8080`.

## Conventions

- Content type: `application/json`
- Authentication: JWT sent as `Authorization: Bearer <token>`
- Roles: `VENUE` and `USER`
- Timestamps are ISO 8601 with the South African Standard Time (SAST) offset, `+02:00` (e.g. `eventDate`: `"2026-10-01T19:00:00+02:00"`)
- Errors are returned with the appropriate HTTP status (JSON body where applicable)

## Error response

Handled exceptions return a JSON body with this shape:

```json
{
  "timestamp": "2026-09-29T08:15:30.123456Z",
  "status": 400,
  "error": "Bad Request",
  "message": "title: must not be blank"
}
```

| Field | Type | Description |
|---|---|---|
| `timestamp` | string | ISO 8601 instant the error occurred |
| `status` | number | HTTP status code |
| `error` | string | HTTP reason phrase |
| `message` | string | Human-readable detail; validation errors join each field as `field: message` |

Note: requests rejected by Spring Security before reaching a controller — a missing/invalid token (`401`) or an authenticated caller lacking the required role (`403`) — return an **empty** body.

## Endpoints

### 1. Register

Create a new account as either a `VENUE` or a `USER`.

```
POST /api/auth/register
```

Request body:

```json
{
  "email": "venue@example.com",
  "password": "Secret123!",
  "role": "VENUE"
}
```

Field rules:

| Field | Rules |
|---|---|
| `email` | Required, valid email address |
| `password` | Required, 8–64 characters, must contain at least one uppercase letter, one lowercase letter, one digit, and one special character |
| `role` | Required, either `VENUE` or `USER` |

Responses:

| Status | Meaning | Body |
|---|---|---|
| 200 | Registered | `{ "token": "<jwt>" }` |
| 400 | Validation error (invalid email, weak password, missing/invalid role) | Error response |
| 409 | Email already registered | Error response |

---

### 2. Login

Verify credentials and obtain a JWT.

```
POST /api/auth/login
```

Request body:

```json
{
  "email": "venue@example.com",
  "password": "Secret123!"
}
```

Responses:

| Status | Meaning | Body |
|---|---|---|
| 200 | Success | `{ "token": "<jwt>" }` |
| 400 | Validation error (invalid email or blank password) | Error response |
| 401 | Invalid credentials | Error response (`message`: `"Invalid credentials"`) |

---

### 3. Create event

Create an event. Protected — requires a JWT from a `VENUE` account.

```
POST /api/events
Authorization: Bearer <jwt>
```

Request body:

```json
{
  "title": "Live Jazz Night",
  "description": "An evening of live jazz.",
  "eventDate": "2026-10-01T19:00:00+02:00",
  "location": "Cape Town"
}
```

Field rules:

| Field | Rules |
|---|---|
| `title` | Required, not blank |
| `description` | Optional |
| `eventDate` | Required, ISO 8601 offset date-time |
| `location` | Required, not blank |

`eventDate` is normalized to the SAST `+02:00` offset on storage and in the response (e.g. `"2026-10-01T17:00:00Z"` is returned as `"2026-10-01T19:00:00+02:00"`).

Responses:

| Status | Meaning | Body |
|---|---|---|
| 200 | Created | The created event (`id`, `title`, `description`, `eventDate`, `location`, `venueId`, `venueEmail`) |
| 400 | Validation error | Error response |
| 401 | Missing/invalid token | Empty |
| 403 | Not a `VENUE` | Empty |

---

### 4. List events (feed)

Public. Returns a paginated list of **all** events, sorted by `eventDate` ascending. (The product spec intends the feed to show upcoming events only; no date filter is applied yet.)

```
GET /api/events?page=0&size=10
```

Query parameters:

| Param | Default | Description |
|---|---|---|
| `page` | `0` | Zero-based page number |
| `size` | `10` | Events per page |

Responses:

| Status | Meaning | Body |
|---|---|---|
| 200 | Success | Spring `Page` of event objects (each `id`, `title`, `description`, `eventDate`, `location`, `venueId`, `venueEmail`) |

The `Page` body includes:

| Field | Description |
|---|---|
| `content` | Array of event objects for the requested page |
| `totalElements` | Total number of events |
| `totalPages` | Total number of pages |
| `number` | Current zero-based page number |
| `size` | Page size |
| `first` / `last` | Whether this is the first / last page |

Pagination: with `N` total events and `size = k`, the number of pages is `P = ceil(N / k)`.

---

## Notes

- `passwordHash` is internal only and never returned by the API.
- The React dev server (`diwakae.ui`) proxies `/api` to this backend.
- Request/response shapes are defined by `dto/` records under each domain (`auth/dto/`, `event/dto/`); DB entities are `user/User.java` and `event/Event.java`.
- `id` values are auto-increment `Long`s.
