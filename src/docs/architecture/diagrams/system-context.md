# System context (C4 level 1)

The Diwakae event board as a black box. There is no external identity provider, queue or
third-party API: the system is self-contained. The only external store is the relational
database, which is in-memory H2 in development and PostgreSQL in production. In production the
system is reached through nginx with Let's Encrypt TLS, and an external uptime monitor polls the
public health endpoint.

```mermaid
flowchart TB
    user["Partygoer<br/>role USER"]
    venue["Venue<br/>role VENUE"]
    monitor["Uptime monitor<br/>external service"]
    system["Diwakae Event Board<br/>React SPA + Spring Boot REST API<br/>nginx + TLS in production"]
    db[("Relational database<br/>H2 in-memory dev / PostgreSQL 18.6 prod")]

    user -->|"browses the public event feed over HTTPS, JSON"| system
    venue -->|"registers / logs in, posts events over HTTPS, JSON"| system
    monitor -->|"probes GET /actuator/health over HTTPS"| system
    system -->|"reads and writes users, cities, genres, events via JPA"| db
```

## Actors

| Actor | Role | What they do | Where it is enforced |
|---|---|---|---|
| Partygoer | `USER` | Register/login, browse and filter the public feed | Registration role comes from `RegisterRequest.role` (`auth/dto/RegisterRequest.java:18`); the feed is public (`config/SecurityConfig.java:111-118`) |
| Venue | `VENUE` | Everything a partygoer can, plus create events | `POST /api/events` requires the `VENUE` role (`config/SecurityConfig.java:130-142`) |
| Uptime monitor | external service | Polls `GET /actuator/health` over HTTPS and alerts when the API stops answering `UP` | Publicly permitted (`config/SecurityConfig.java:166-172`); only the health endpoint is exposed (`application.properties:5-6`) |

## Notes

- The frontend is a sibling repository, `diwakae.ui`, and is treated as part of the system.
- nginx and the TLS certificate terminate the public traffic in production; they sit inside the
  system boundary and are detailed in the container diagram
  (`src/docs/architecture/diagrams/containers.md`).
- There is no email verification, payment or notification integration in MVP1
  (`mvp1-specification.md:111-113`).
