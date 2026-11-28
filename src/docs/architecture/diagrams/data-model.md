# Data model (entity relationship)

Ten application tables. `users`, `cities`, `events`, `event_genres` and `genres` are the MVP1 core;
`venue_profiles`, `venue_images`, `event_images`, `email_verification_tokens` and `contact_messages`
were added by later migrations. In dev Hibernate generates the schema (`ddl-auto=create-drop`,
Flyway disabled); in prod Flyway applies `db/migration/V1__baseline.sql` through
`V10__events_require_venue_profile.sql`, and Hibernate `ddl-auto=validate` then proves on every boot
that the entities and the migrations agree. The entities and the migrations therefore have to change
together, and schema evolution is a new migration, not an entity-only edit.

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
        varchar contact_person
        varchar phone
        varchar street_address
        varchar suburb
        varchar postal_code
        varchar venue_type
        text description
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
        timestamp created_at
    }

    EMAIL_VERIFICATION_TOKENS {
        bigint id PK
        bigint user_id FK
        varchar token_hash UK
        timestamp expires_at
        timestamp used_at
        timestamp created_at
    }

    CONTACT_MESSAGES {
        bigint id PK
        varchar category
        varchar name
        varchar email
        text message
        bigint user_id FK
        timestamp created_at
        varchar status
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
        timestamp created_at
    }
```

## Tables and constraints

The diagram shows the application tables only. A production database additionally contains
Flyway's internal `flyway_schema_history` bookkeeping table (applied versions, checksums, success
flags). Flyway creates and manages it itself; it is not mapped to a JPA entity and is omitted from
the ER diagram.

| Table | Entity | Key columns | Constraints / indexes |
|---|---|---|---|
| `users` | `user/User.java` | `id` identity PK | `email` unique and not null; `password_hash` not null; `role` not null, stored as `VARCHAR` enum name; `created_at` not null, not updatable; `verified_at` nullable (`user/User.java:26-57`) |
| `cities` | `city/City.java` | `id` identity PK | `name` unique and not null |
| `genres` | `genre/Genre.java` | `id` identity PK | `name` unique and not null |
| `venue_profiles` | `venue/VenueProfile.java` | `id` identity PK; `user_id` FK -> `users.id` | one account may own many pages (no unique `user_id`); required text columns and `venue_type` not null (`venue/VenueProfile.java:29-78`) |
| `venue_images` | `venue/VenueImage.java` | `id` identity PK; `venue_id` FK -> `venue_profiles.id` | `uk_venue_images_venue_position` (venue_id, position); `idx_venue_images_venue_id`; `position BETWEEN 1 AND 3` check (`venue/VenueImage.java:26-61`) |
| `events` | `event/Event.java` | `id` identity PK; `venue_profile_id` FK -> `venue_profiles.id`; `city_id` FK -> `cities.id` | `title`, `event_date`, `venue_profile_id`, `city_id` not null; indexes on `city_id` and `venue_profile_id` (`event/Event.java:25-57`) |
| `event_genres` | `event/EventGenre.java` | `id` identity PK; `event_id` FK; `genre_id` FK | `uk_event_genres_event_position` (event_id, position); `uk_event_genres_event_genre` (event_id, genre_id); `idx_event_genres_genre_id` (`event/EventGenre.java:25-53`) |
| `event_images` | `event/EventImage.java` | `id` identity PK; `event_id` FK -> `events.id` | `uk_event_images_event_position` (event_id, position); `idx_event_images_event_id`; `position BETWEEN 1 AND 3` check (`event/EventImage.java:27-64`) |
| `email_verification_tokens` | `auth/EmailVerificationToken.java` | `id` identity PK; `user_id` FK -> `users.id` | `token_hash` unique and not null; only the hash is stored; `used_at` nullable (`auth/EmailVerificationToken.java:25-46`) |
| `contact_messages` | `contact/ContactMessage.java` | `id` identity PK; nullable `user_id` FK -> `users.id` | `category`, `name`, `email`, `message`, `created_at`, `status` not null; `status` starts `NEW` (`contact/ContactMessage.java:25-54`) |

## Rules encoded in the model

- An event belongs to exactly one venue page (`venue_profile_id`), and the venue page belongs to an
  account. The event stores the page id as a plain scalar, not a `VenueProfile` association, so the
  event feature never reaches into the venue entity (`event/Event.java:36-44`).
- An event has exactly one city (`@ManyToOne`, `nullable = false`) (`event/Event.java:55-57`).
- An event's genres are an ordered list; `position` is a display order and `position == 1` is the
  "main" genre by convention only — there is no separate flag (`event/EventGenre.java:18-23`,
  `event/Event.java:59-70`).
- Cascade `ALL` plus `orphanRemoval` means saving an event persists its genre links and images, and
  any removal is propagated (`event/Event.java:67,79`).
- The unique constraints prevent duplicate genre links, duplicate positions per event, and duplicate
  image positions per event/page; the check constraints keep image positions in 1..3
  (`event/EventGenre.java:28-31`, `event/EventImage.java:30-34`, `venue/VenueImage.java:29-33`).

## Seed data

Development: `src/main/resources/import.sql` seeds one venue user, four cities, seven genres and
~30 events with their `event_genres` links. Hibernate runs it only when it creates the schema from
scratch (`create`/`create-drop`), i.e. in the dev profile; it never runs in prod
(`import.sql:1-5`). The seeded venue password is a BCrypt hash; the login is `venue@example.com`
(`import.sql:7`).

Production: reference data comes from the migration
`db/migration/V2__seed_reference_data.sql` — four cities and seven genres, with no demo venue or
events (`V2__seed_reference_data.sql:1-2`). Flyway is disabled in dev so the two seed paths never
overlap (`application-dev.properties:10-11`). The `V5__venue_profiles.sql` backfill creates one
profile per existing `VENUE` account; `V9__venue_profile_multi.sql` removes the one-profile rule and
adds `events.venue_profile_id`; `V10__events_require_venue_profile.sql` makes that column required
and drops the old `events.venue_id`.
