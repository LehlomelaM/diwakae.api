# models/ — subagent tasks

JPA entities (implemented — verify against the spec, adjust as needed).

- `User.java` → table `users`: `id`, `email` (unique), `passwordHash` (`password_hash`, BCrypt), `role` (`VENUE`/`USER`), `createdAt` (`created_at`).
- `Event.java` → table `events`: `id`, `venue` (ManyToOne → `users.id`, column `venue_id`), `title`, `description` (TEXT), `eventDate` (`event_date`, SAST `+02:00`), `location`.

Considerations:
- Ensure `createdAt` is populated on creation (e.g. `@PrePersist` or set in `AuthService`).
- Decide how `role` is stored/validated (simple `String` vs enum). Keep consistent with `dto/` and `services/`.

Existing structure is a stub baseline; no logic expected here.