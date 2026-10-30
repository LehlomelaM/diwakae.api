# MVP 2 Specification — Backend

Scope: the Spring Boot service in `diwakae`. Frontend work is in
`diwakae.ui/docs/MVP2-PLAN.md`.

This document lists **what has to be done**. It is not an implementation.

## Objective

1. Venues have a real public profile with details and up to 3 images.
2. Accounts must verify their email before doing anything.
3. Venues can edit and delete their own events.
4. The site has a contact channel with categories.

## Decisions already taken

- Hard delete for events: the row goes, children cascade, image files are removed from disk.
- Capacity and VAT/company number are **out**.
- The registration 409 "email already registered" is **kept** (friendlier; enumeration risk accepted).
- Verification is **blocking**: an unverified account can do nothing except verify and resend.
- Venue images: up to **3**, same storage pipeline as event images.

## Mail addresses (decided, for now)

- verification mail: **from** `no-reply@lehlo.co.za`
- contact-form receiving inbox: **`dev@lehlo.co.za`**

Both use `lehlo.co.za`, not `diwakae.com`, for now. Requires a provider (Resend / Postmark /
Mailgun / SES) and SPF/DKIM records on `lehlo.co.za`. Nothing can send mail today; there is no SMTP
or provider client in the project.

---

## 1. Schema (Flyway)

### V5 — venue profiles and images

`venue_profiles`

| Column | Notes |
|---|---|
| `id` | PK |
| `user_id` | FK `users.id`, UNIQUE, NOT NULL |
| `venue_name` | NOT NULL, public |
| `contact_person` | NOT NULL |
| `phone` | NOT NULL |
| `street_address` | NOT NULL |
| `suburb` | NOT NULL |
| `postal_code` | NOT NULL |
| `venue_type` | NOT NULL, enum as string |
| `description` | TEXT, nullable |
| `created_at`, `updated_at` | TIMESTAMPTZ |

Backfill: for every existing `users` row with role `VENUE`, insert a profile using its `name` as
`venue_name` and the same value as `contact_person`. Existing venue accounts then have to fill the
rest through the profile page.

`venue_images`

| Column | Notes |
|---|---|
| `id` | PK |
| `venue_id` | FK `venue_profiles.id`, ON DELETE CASCADE |
| `object_key` | NOT NULL |
| `position` | SMALLINT 1..3 |
| `width`, `height` | INT |
| `created_at` | TIMESTAMPTZ |

Constraints: unique `(venue_id, position)`, check `position BETWEEN 1 AND 3`.
Index on `venue_id`.

### V6 — email verification

`users` gains `verified_at TIMESTAMPTZ NULL`.

`email_verification_tokens`

| Column | Notes |
|---|---|
| `id` | PK |
| `user_id` | FK `users.id`, ON DELETE CASCADE |
| `token_hash` | NOT NULL, UNIQUE — store a hash, never the raw token |
| `expires_at` | NOT NULL, now + 24h |
| `used_at` | NULL until consumed |
| `created_at` | NOT NULL |

Index on `user_id`. Only the newest token for a user is valid.

### V7 — feed index

`CREATE INDEX idx_events_event_date ON events (event_date);`

---

## 2. Email verification

### Registration

`POST /api/auth/register` changes shape:

- Creates the user with `verified_at = NULL`.
- Creates a verification token and sends the email.
- Returns **201 with a message only** — no JWT.
- Still returns 409 for a duplicate email (decision above).
- If mail sending fails, the account is still created and the response still says check your
  email; the failure is logged, and resend is the recovery path.

### New endpoints

| Method | Path | Access | Behaviour |
|---|---|---|---|
| `POST` | `/api/auth/verify` | public | Body `{ token }`. Marks `verified_at`, burns the token, returns a JWT. |
| `POST` | `/api/auth/resend` | public | Body `{ email }`. Always 202, always the same message. Invalidates older tokens. |

### Login

`POST /api/auth/login`:

- Wrong email or password → 401 as today.
- Correct credentials but `verified_at` is null → **403** with a distinct message
  ("Verify your email before signing in"), because the caller already proved the password.

### Effects elsewhere

- The JWT filter is unchanged; only login and register change.
- Any account created before V6 is unverified. Decide whether to backfill `verified_at` for existing
  users so current venues are not locked out. **Recommendation: backfill existing rows.**

### Mail content

One template: subject, a short body, and a link to
`{frontend}/verify-email?token=...`. Plain text plus simple HTML. No tracking pixels.

---

## 3. Venue profiles

New package `co.za.diwakae.venue`, mirroring the `event` package layout
(entity, repository, service, controller, DTOs).

| Method | Path | Access |
|---|---|---|
| `GET` | `/api/venues/me` | authenticated `VENUE` |
| `PATCH` | `/api/venues/me` | authenticated `VENUE` |
| `POST` | `/api/venues/me/images` | authenticated `VENUE`, multipart part `file` |
| `DELETE` | `/api/venues/me/images/{imageId}` | authenticated `VENUE` |

Rules:

- One profile per venue account; created at registration.
- `PATCH` accepts any subset of the editable fields; unknown or blank required fields are rejected
  with the existing validation shape.
- Images: reuse `ImageProcessor`, `ImageVariantPolicy` and `LocalImageStorage` unchanged. Object key
  prefix becomes `venues/{profileId}/{uuid}` — the key pattern in `LocalImageStorage` currently only
  allows `events/...` and must be widened to a whitelist of prefixes.
- Same limits as events: JPEG/PNG, 10MB per file, 3 images, max 3 positions.
- Deleting an image returns 204 and cleans up files best-effort, same as events.

`VenueResponse` (public-safe): id, venue name, contact person, phone, address fields, type,
description, images. **Never** expose `password_hash` or the account email.

The event feed should start returning the venue name and profile image so cards and the popup can
show the real venue. That is an additive `EventResponse` change plus the join.

---

## 4. Event edit and delete

| Method | Path | Access | Notes |
|---|---|---|---|
| `GET` | `/api/events/{id}` | public | Needed by the edit form and by any direct link. |
| `PATCH` | `/api/events/{id}` | `VENUE`, owner only | Partial update. |
| `DELETE` | `/api/events/{id}` | `VENUE`, owner only | 204. Hard delete. |
| `GET` | `/api/venues/me/events` | `VENUE` | Paged list of the venue's own events, past and future. |

Do **not** use `/api/events/mine` — it collides with `/api/events/{id}`.

Rules:

- Ownership check reuses the existing `requireOwner` logic in `EventService`.
- `PATCH` validates the same rules as create: future date (relative to the new value), 1–3 unique
  genres, known city.
- Deleting an event removes its image files from disk after the row delete commits, same
  best-effort pattern as image deletion. Today nothing deletes event files on event removal.
- `GET /api/events/{id}` returns 404 for a missing id and must not leak private venue data.
- Existing `GET /api/events` must not start returning past events by default; unchanged.

---

## 5. Contact

`contact_messages`

| Column | Notes |
|---|---|
| `id` | PK |
| `category` | enum: `COMPLAINT`, `IMPROVEMENT`, `QUERY`, `SITE_PROBLEM`, `CONTENT_REPORT`, `ACCOUNT_HELP`, `VENUE_PARTNERSHIP` |
| `name` | NOT NULL |
| `email` | NOT NULL |
| `message` | TEXT, NOT NULL, length-capped |
| `user_id` | FK `users.id`, nullable |
| `created_at` | NOT NULL |
| `status` | `NEW` / `READ` / `CLOSED`, default `NEW` |

`POST /api/contact`:

- Public.
- Validates category is one of the enum values, email is well formed, message within limits.
- Stores the message. Sends nothing for now — reading it means querying the table.
- Returns 201 with a confirmation message only.
- Rate-limited at the edge: add `/api/contact` to the existing nginx `limit_req` zone.

No admin UI in MVP 2; messages are read from the database.

---

## 6. Security configuration

Add to `SecurityConfig`:

- permit `POST /api/auth/verify`, `POST /api/auth/resend`, `POST /api/contact`.
- permit `GET /api/events/*` (single event) in addition to the collection and filters.
- `PATCH` must be added to the CORS allowed methods — it currently allows only
  `GET, POST, DELETE`.
- everything under `/api/venues/**` requires an authenticated `VENUE`.

---

## 7. Tests

- Migration and profile backfill.
- Register returns no token and creates a verification token.
- Verify: valid, expired, already used, superseded.
- Login: unverified is 403, verified returns a token.
- Resend always 202, and does not reveal whether the account exists.
- Venue profile: get, patch, ownership, validation.
- Venue images: 3-image cap, wrong type, oversize, delete, prefix guard.
- Event get by id: 200 and 404.
- Event patch and delete: owner only, 403 for another venue, files removed on delete.
- Contact: each category accepted, invalid category rejected.
- Update REST Docs for every changed endpoint.

## Out of scope

Capacity, VAT/company number, admin moderation UI, password reset, event approval workflow,
notification preferences.
