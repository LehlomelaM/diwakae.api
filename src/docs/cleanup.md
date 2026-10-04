# Cleanup backlog

Living list of cleanups and refactors. This is maintainer work, not agent work — the agent briefs do not link to it and do not own these items. When an item is done, delete it from this file.

## Architecture cleanup

_(none outstanding)_

## EventService cleanup

- [ ] N+1 query in `getEvents` — `toResponse` touches the LAZY `venue` per row. Use `@EntityGraph(attributePaths = "venue")` or a join-fetch query.
- [ ] Consider MapStruct for the manual `toResponse` mapping as DTOs grow.
- [ ] Scheduled/batch job to delete old events.