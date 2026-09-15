# repositories/ — subagent tasks

Spring Data JPA interfaces (implemented).

- `UserRepository.java` — already has `findByEmail`, `existsByEmail`.
- `EventRepository.java` — extends `JpaRepository`; pagination comes from `findAll(Pageable)`.

Add any derived queries the services need, e.g.:
- `Page<Event> findAllByOrderByEventDateAsc(Pageable pageable)` for the feed.
- Filtering future (upcoming) events by `eventDate >= now`.

Convention: prefer derived query method names over `@Query` unless the query is complex.