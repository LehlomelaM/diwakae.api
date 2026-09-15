# controllers/ — subagent tasks

The API contract lives in [`docs/API.md`](../../../../../../../docs/API.md) — treat it as the source of truth for paths, methods, request/response shapes, and status codes.

REST endpoint mappings (files already delegate to services).

- `AuthController.java` — `POST /api/auth/register`, `POST /api/auth/login`.
- `EventController.java` — `POST /api/events`, `GET /api/events?page=&size=`.

Things to finish while implementing the services:
- Add `@Valid` + Jakarta validation on request bodies (email format, non-blank fields, role in `{VENUE, USER}`).
- Return proper status codes and structured error responses (e.g. `409` on duplicate email, `401`/`403` from Spring Security).
- For `createEvent`, obtain the authenticated `VENUE` user (via `SecurityContext`/`@AuthenticationPrincipal`) rather than trusting the request body.

Keep controllers thin — business logic belongs in `services/`.