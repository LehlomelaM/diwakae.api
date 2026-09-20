# Diwakae API

REST API for the MVP1 Event Board. Base URL: `http://localhost:8080`.

## Conventions

- Content type: `application/json`
- Authentication: JWT sent as `Authorization: Bearer <token>`
- Roles: `VENUE` and `USER`
- Timestamps are ISO 8601 with the South African Standard Time (SAST) offset, `+02:00` (e.g. `eventDate`: `"2026-10-01T19:00:00+02:00"`)
- Errors are returned with the appropriate HTTP status (JSON body where applicable)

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
  "password": "secret123",
  "role": "VENUE"
}
```

Responses:

| Status | Meaning | Body |
|---|---|---|
| 200 | Created | `{ "token": "<jwt>" }` |
| 409 | Email already registered | — |
| 400 | Validation error | — |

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
  "password": "secret123"
}
```

Responses:

| Status | Meaning | Body |
|---|---|---|
| 200 | Success | `{ "token": "<jwt>" }` |
| 401 | Invalid credentials | — |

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

Responses:

| Status | Meaning | Body |
|---|---|---|
| 200 | Created | The created event (`id`, `title`, `description`, `eventDate`, `location`, `venueId`, `venueEmail`) |
| 401 | Missing/invalid token | — |
| 403 | Not a `VENUE` | — |

---

### 4. List events (feed)

Public. Returns a paginated list of upcoming events.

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

Pagination: with `N` total events and `size = k`, the number of pages is `P = ceil(N / k)`.

---

## Notes

- `passwordHash` is internal only and never returned by the API.
- The React dev server (`diwakae.ui`) proxies `/api` to this backend.
- `dto/` records define request/response shapes; `models/` are the DB entities.