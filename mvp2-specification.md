# MVP 2 Specification — Backend

Scope: the Spring Boot service in `diwakae`. Frontend work is in
`diwakae.ui/docs/MVP2-PLAN.md`.

This document lists **what has to be done**. It is not an implementation.

> **Status note:** corrected against the implemented backend (November 2026). Verified from
> `VenueController`, `VenueEventsController`, `ContactService`, `SecurityConfig`, `CorsConfig` and
> the Flyway migrations V5–V10. The headline deltas: venues are now multi-page per account (no
> `/api/venues/me`), the venue page's event list is public and owned by the event feature, events
> hang off the venue profile (`venue_profile_id` NOT NULL), and contact does send a best-effort
> site-inbox notification after commit.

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
- **Multi-venue:** one account may own several venue pages, and each page owns its events (V9, V10).
  Pages are created explicitly; nothing is backfilled.

## Mail addresses (decided, for now)

- verification mail: **from** `no-reply@lehlo.co.za`
- contact-form receiving inbox: **`dev@lehlo.co.za`**

Both use `lehlo.co.za`, not `diwakae.com`, for now. Requires a provider (Resend / Postmark /
Mailgun / SES) and SPF/DKIM records on `lehlo.co.za`. Mail is sent through `SmtpMailService`
(prod SMTP host `smtp.mail.me.com`); in dev no SMTP host is configured, so nothing is actually
delivered.

---

## 1. Schema (Flyway)

Migrations run **V1 through V10** in order.

### V5 — venue profiles and images

`venue_profiles`

| Column | Notes |
|---|---|
| `id` | PK |
| `user_id` | FK `users.id`, NOT NULL, UNIQUE at V5 — **V9 drops the uniqueness** (multi-venue) |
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
`venue_name` and the same value as `contact_person` (email local-part when the name is blank). The
required address fields and `venue_type` have no source data, so they get placeholders the venue
replaces through `PATCH /api/venues/{venueId}`. `'OTHER'` must therefore exist in the `VenueType`
enum.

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

### V8 — contact messages

`contact_messages` — see the table in §5. Adds indexes on `created_at`, `status` and `user_id`.

### V9 — venue profile multi

- Drops the UNIQUE constraint on `venue_profiles.user_id`: one account may own several pages. The
  FK (`ON DELETE CASCADE`) stays, so deleting an account still removes all of its venues.
- Adds `events.venue_profile_id BIGINT NULL REFERENCES venue_profiles(id)` plus
  `idx_events_venue_profile_id`. Nullable at this stage because the running code still wrote
  `events.venue_id`.
- No backfill: nothing is deployed, the dev seed is recreated by `import.sql`.

### V10 — events require venue profile

- `events.venue_profile_id` becomes **NOT NULL** (code now maps the venue profile only).
- Drops `events.venue_id` and its foreign key. Events belong to a venue page, not an account.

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

| Method | Path | Access | Behaviour |
|---|---|---|---|
| `POST` | `/api/venues` | authenticated `VENUE` | Creates one venue page; **201** + `VenueProfileResponse`. Only `venueName` is required; the rest get safe defaults. |
| `GET` | `/api/venues` | authenticated `VENUE` | The caller's own pages (list). |
| `GET` | `/api/venues/{venueId}` | **public** | Public profile of one page. |
| `PATCH` | `/api/venues/{venueId}` | `VENUE`, owner page only | Partial update, existing validation shape. |
| `POST` | `/api/venues/{venueId}/images` | `VENUE`, owner page only | Multipart part `file`; **201** + image. |
| `PUT` | `/api/venues/{venueId}/images/order` | `VENUE`, owner page only | Body `{ imageIds }`; 200 + updated profile. |
| `DELETE` | `/api/venues/{venueId}/images/{imageId}` | `VENUE`, owner page only | **204**. |

Rules:

- **There is no `/api/venues/me`.** One account may own several pages, and pages are created
  explicitly via `POST /api/venues` — not at registration.
- The owner is always the authenticated principal, never the request body. Owner-scoped routes
  answer **404** for another account's page, so the endpoint never confirms that a page the caller
  cannot change exists.
- `PATCH` accepts any subset of the editable fields; unknown or blank required fields are rejected
  with the existing validation shape.
- Images: reuse `ImageProcessor`, `ImageVariantPolicy` and `LocalImageStorage` unchanged. Object key
  prefix becomes `venues/{profileId}/{uuid}` — the key pattern in `LocalImageStorage` must be
  widened to a whitelist of prefixes.
- Same limits as events: JPEG/PNG, 10MB per file, 3 images, positions 1..3.
- Deleting an image returns 204 and cleans up files best-effort, same as events.

`VenueProfileResponse` (public-safe): id, venue name, contact person, phone, address fields, type,
description, images. **Never** expose the account email, a password hash, or the owner id.

The event feed should start returning the venue name and profile image so cards and the popup can
show the real venue. That is an additive `EventResponse` change plus the join.

---

## 4. Event edit and delete

| Method | Path | Access | Notes |
|---|---|---|---|
| `GET` | `/api/events/{id}` | public | Needed by the edit form and by any direct link. |
| `PATCH` | `/api/events/{id}` | `VENUE`, owner page only | Partial update. |
| `DELETE` | `/api/events/{id}` | `VENUE`, owner page only | 204. Hard delete. |
| `GET` | `/api/venues/{venueId}/events` | **public** | Paged list of one venue page's events, **past and future**. Owned by the event feature (`VenueEventsController`), not the venue feature. |

There is no venue-only "my events" list anymore: the page's list is public read data like the main
feed.

Rules:

- Events belong to a venue page, not an account: the create request names the venue profile and
  `events.venue_profile_id` is NOT NULL (V10).
- Ownership check is `eventAccess.requireOwnerOrHide` in `EventService`; another venue's event is
  rejected (403/404) without confirming that it exists.
- `PATCH` validates the same rules as create: future date (relative to the new value), 1–3 unique
  genres, known city.
- Deleting an event removes its image files from disk after the row delete commits, same
  best-effort pattern as image deletion. Today nothing deletes event files on event removal.
- `GET /api/events/{id}` returns 404 for a missing id and must not leak private venue data.
- Existing `GET /api/events` must not start returning past events by default; unchanged.

---

## 5. Contact

`contact_messages` (V8)

| Column | Notes |
|---|---|
| `id` | PK |
| `category` | enum: `COMPLAINT`, `IMPROVEMENT`, `QUERY`, `SITE_PROBLEM`, `CONTENT_REPORT`, `ACCOUNT_HELP`, `VENUE_PARTNERSHIP` |
| `name` | NOT NULL |
| `email` | NOT NULL |
| `message` | TEXT, NOT NULL, length-capped |
| `user_id` | FK `users.id`, nullable, ON DELETE SET NULL |
| `created_at` | NOT NULL |
| `status` | `NEW` / `READ` / `CLOSED`, default `NEW` |

`POST /api/contact`:

- Public.
- Validates category is one of the enum values, email is well formed, message within limits
  (5000 chars).
- Rate-limited on two layers: `ContactRateLimiter` rejects with **429** (standard `ErrorResponse`),
  and the nginx `limit_req` zone guards at the edge.
- Stores the message. **After the transaction commits**, sends a best-effort notification to the
  site inbox (`app.mail.inbox`, default `dev@lehlo.co.za`) through `MailService` /
  `SmtpMailService`; a mail failure is logged and never changes the visitor's 201.
- Returns 201 with a confirmation message only.

No admin UI in MVP 2; messages are read from the database.

---

## 6. Security configuration

Owned by `SecurityConfig` (rules apply in declaration order, narrower first) and `CorsConfig`:

- `/api/auth/**` is **public**; unverified accounts are rejected by the service, never by a
  filter-chain rule.
- Public GET: `/api/events`, `/api/events/filters`, `/api/events/*` (single event), `/api/cities`,
  `/api/genres`, `/media/**`.
- Public POST `/api/contact`.
- Public GET `/api/venues/*` (single page) and `/api/venues/*/events` (page event list). `*` matches
  exactly one segment, so `GET /api/venues` (the caller's own list) keeps the VENUE rule.
- Event writes are VENUE-only: `POST /api/events`, `POST /api/events/*/images`,
  `PUT /api/events/*/images/order`, `DELETE /api/events/*/images/*`, `PATCH /api/events/*`,
  `DELETE /api/events/*`. These rules only prove the role; ownership stays in `EventService`.
- Everything else under `/api/venues/**` requires an authenticated `VENUE`.
- Filter-chain denials are status-only (empty-body 401/403) by design; they are not routed through
  `GlobalExceptionHandler`.
- CORS (`CorsConfig`) already allows `GET, POST, PATCH, PUT, DELETE` — no change needed.

---

## 7. Tests

- Migration and profile backfill.
- Register returns no token and creates a verification token.
- Verify: valid, expired, already used, superseded.
- Login: unverified is 403, verified returns a token.
- Resend always 202, and does not reveal whether the account exists.
- Venue profile: create, own list, public get, patch, cross-account 404 ownership, validation.
- Venue images: 3-image cap, wrong type, oversize, delete, reorder, prefix guard.
- Venue page events: public paged list, past and future.
- Event get by id: 200 and 404.
- Event patch and delete: owner only, 403 for another venue, files removed on delete.
- Contact: each category accepted, invalid category rejected, rate limiter 429, site-inbox
  notification.
- Update REST Docs for every changed endpoint.

## Out of scope

Capacity, VAT/company number, admin moderation UI, password reset, event approval workflow,
notification preferences.
