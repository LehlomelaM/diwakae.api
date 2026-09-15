# dto/ — subagent tasks

Request/response records (implemented). Map between these and `models/` in `services/`.

- `RegisterRequest(email, password, role)` — add Jakarta validation (`@Email`, `@NotBlank`, role check).
- `LoginRequest(email, password)`.
- `EventRequest(title, description, eventDate, location)` — used by `EventService.createEvent`.
- `AuthResponse(token)` — returned from register/login.

Consider adding a response DTO for the event feed (avoid serializing the `User`/venue entity and lazy relations). Add validation annotations here and enable `@Valid` in the controllers.