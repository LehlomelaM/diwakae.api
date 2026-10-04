# MVP1 — User (diwakae-user)

**Audience:** the `diwakae-user` subagent. **Read this before changing the user entity, roles, or
user lookups** (`User`, `UserRepository`, `Role`).

This is the authoritative MVP1 requirement set for the user domain, derived from the project spec.
Every item cites its source; nothing here is a new requirement. The checklist below is what must
hold for MVP1 — verify it, don't just skim it. Suggestions that are *not* spec requirements live
separately in `suggestion.md` (project root).

Sources: `mvp1-specification.md`, `src/docs/API.md`.

## Scope

- `models/User.java` — the user database blueprint (`mvp1-specification.md:53`).
- `repositories/UserRepository.java` — database interaction (`mvp1-specification.md:56`).

## `users` table

(`mvp1-specification.md:19-25`)

- [ ] `id` — primary key (`UUID` or auto-increment integer).
- [ ] `email` — string, unique.
- [ ] `name` — string; required for `VENUE`, optional for `USER`.
- [ ] `password_hash` — string, encrypted via BCrypt.
- [ ] `role` — string, either `'VENUE'` or `'USER'`.
- [ ] `created_at` — timestamp.

## Response exposure

- [ ] `passwordHash` is internal only and is never returned by the API (`src/docs/API.md`).
