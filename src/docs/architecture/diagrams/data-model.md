# Data model (entity relationship)

Five application tables. `users`, `cities` and `events` come from the MVP1 spec; `genres` and the
`event_genres` join table were added afterwards for genre filtering. In dev Hibernate generates the
schema (`ddl-auto=create-drop`, Flyway disabled); in prod Flyway applies
`db/migration/V1__baseline.sql` and Hibernate `ddl-auto=validate` then proves on every boot that
the entities and the migration agree. The entities and `V1__baseline.sql` therefore have to change
together, and schema evolution is a new migration, not an entity-only edit.

```mermaid
erDiagram
    USERS ||--o{ EVENTS : "hosts via venue_id"
    CITIES ||--o{ EVENTS : "located in via city_id"
    EVENTS ||--o{ EVENT_GENRES : "tagged with"
    GENRES ||--o{ EVENT_GENRES : "applied to"

    USERS {
        bigint id PK
        varchar email UK
        varchar name
        varchar password_hash
        varchar role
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
        bigint venue_id FK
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
```

## Tables and constraints

The diagram shows the five application tables only. A production database additionally contains
Flyway's internal `flyway_schema_history` bookkeeping table (applied versions, checksums, success
flags). Flyway creates and manages it itself; it is not mapped to a JPA entity and is omitted from
the ER diagram.

| Table | Entity | Key columns | Constraints / indexes |
|---|---|---|---|
| `users` | `user/User.java` | `id` identity PK | `email` unique and not null; `password_hash` not null; `role` not null, stored as `VARCHAR` enum name; `created_at` not null, not updatable |
| `cities` | `city/City.java` | `id` identity PK | `name` unique and not null |
| `genres` | `genre/Genre.java` | `id` identity PK | `name` unique and not null |
| `events` | `event/Event.java` | `id` identity PK; `venue_id` FK -> `users.id`; `city_id` FK -> `cities.id` | `title`, `event_date`, `venue_id`, `city_id` not null; `idx_events_city_id` on `city_id` (`event/Event.java:18`) |
| `event_genres` | `event/EventGenre.java` | `id` identity PK; `event_id` FK; `genre_id` FK | `uk_event_genres_event_position` (event_id, position); `uk_event_genres_event_genre` (event_id, genre_id); `idx_event_genres_genre_id` (`event/EventGenre.java:19-25`) |

## Rules encoded in the model

- An event has exactly one venue (`@ManyToOne`, `nullable = false`) and exactly one city
  (`event/Event.java:30-45`).
- An event's genres are an ordered list; `position` is a display order and `position == 1` is the
  "main" genre by convention only — there is no separate flag (`event/EventGenre.java:11-16`,
  `event/Event.java:47-53`).
- Cascade `ALL` plus `orphanRemoval` means saving an event persists its genre links and any
  removal is propagated (`event/Event.java:50`).
- The unique constraints prevent duplicate links and duplicate positions per event
  (`event/EventGenre.java:21-24`).

## Seed data

Development: `src/main/resources/import.sql` seeds one venue user, four cities, seven genres and
~30 events with their `event_genres` links. Hibernate runs it only when it creates the schema from
scratch (`create`/`create-drop`), i.e. in the dev profile; it never runs in prod
(`import.sql:1-5`). The seeded venue password is a BCrypt hash; the login is `venue@example.com`
(`import.sql:7`).

Production: reference data comes from the migration
`db/migration/V2__seed_reference_data.sql` — four cities and seven genres, with no demo venue or
events (`V2__seed_reference_data.sql:1-2`). Flyway is disabled in dev so the two seed paths never
overlap (`application-dev.properties:10-11`).
