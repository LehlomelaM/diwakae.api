# MVP1 — Authentication (diwakae-auth)

**Audience:** the `diwakae-auth` subagent. **Read this before changing registration, login,
passwords, or JWT handling** (`AuthController`, `AuthService`, `JwtService`,
`JwtAuthenticationFilter`, the auth DTOs).

This is the authoritative MVP1 requirement set for the authentication domain, derived from the
project spec. Every item cites its source; nothing here is a new requirement. The checklist below
is what must hold for MVP1 — verify it, don't just skim it. Suggestions that are *not* spec
requirements live separately in `suggestion.md` (project root).

Sources: `mvp1-specification.md`, `docs/API.md`, `docs/TECHNOLOGIES.md`.

## Scope

- `controllers/AuthController.java` — the auth API endpoints (`mvp1-specification.md:50`).
- `services/AuthService.java` — auth business logic (`mvp1-specification.md:59`).

## Register

`POST /api/auth/register` — creates a new user/venue (`mvp1-specification.md:65`).

- [ ] Request body: `email`, `password`, `role` (`docs/API.md:25-31`).
- [ ] `role` is either `VENUE` or `USER` (`docs/API.md:17`, `mvp1-specification.md:9`).
- [ ] Success returns `200` with `{ "token": "<jwt>" }` (`docs/API.md:37`).
- [ ] Email already registered returns `409` (`docs/API.md:38`).
- [ ] Validation error returns `400` (`docs/API.md:39`).

## Login

`POST /api/auth/login` — verifies password, returns a JWT token (`mvp1-specification.md:66`).

- [ ] Request body: `email`, `password` (`docs/API.md:53-57`).
- [ ] Success returns `200` with `{ "token": "<jwt>" }` (`docs/API.md:64`).
- [ ] Invalid credentials return `401` (`docs/API.md:65`).

## Password storage

- [ ] `password_hash` is encrypted via BCrypt (`mvp1-specification.md:23`).

## Tokens

- [ ] JWT generation/validation uses jjwt (api/impl/jackson) (`docs/TECHNOLOGIES.md:14`).

## Out of scope for MVP1

- Verify email after registration (`mvp1-specification.md:104`).