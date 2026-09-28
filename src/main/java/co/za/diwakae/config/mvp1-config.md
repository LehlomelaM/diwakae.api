# MVP1 — Config / Security (diwakae-config)

**Audience:** the `diwakae-config` subagent. **Read this before changing security wiring**
(`SecurityConfig`, access rules, CORS).

This is the authoritative MVP1 requirement set for the config/security domain, derived from the
project spec. Every item cites its source; nothing here is a new requirement. The checklist below
is what must hold for MVP1 — verify it, don't just skim it. Suggestions that are *not* spec
requirements live separately in `suggestion.md` (project root).

Sources: `mvp1-specification.md`, `docs/API.md`, `docs/TECHNOLOGIES.md`.

## Scope

- `config/` holds the Security and CORS configurations (`mvp1-specification.md:47`).

## Roles

- [ ] Two roles exist: `VENUE` and `USER` (`docs/API.md:9`, `mvp1-specification.md:24`).

## Endpoint access rules

- [ ] `POST /api/auth/register` is reachable without a token (`mvp1-specification.md:65`).
- [ ] `POST /api/auth/login` is reachable without a token (`mvp1-specification.md:66`).
- [ ] `POST /api/events` is a protected route: only a logged-in `VENUE` can create an event
      (`mvp1-specification.md:67`).
- [ ] `GET /api/events` is a public route (`mvp1-specification.md:68`).

## Authentication mechanism

- [ ] JWT is sent as `Authorization: Bearer <token>` (`docs/API.md:8`).
- [ ] JWT tokens are handled with jjwt (`docs/TECHNOLOGIES.md:14`).

## Status codes

- [ ] Missing/invalid token returns `401` (`docs/API.md:94`).
- [ ] A non-`VENUE` attempting to create an event returns `403` (`docs/API.md:95`).

## CORS

- [ ] CORS is configured as part of the `config/` security configuration
      (`mvp1-specification.md:47`).

## AI note

- The `React` dev server proxies `/api` to the backend (`docs/API.md:127`).