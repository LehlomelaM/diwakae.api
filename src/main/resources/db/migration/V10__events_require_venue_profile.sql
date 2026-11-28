-- MVP2: events belong to a venue page, not the owning account.
--
-- V9 added venue_profile_id as nullable while the running code still wrote events.venue_id.
-- The code now maps venue_profile_id only, so the column becomes required and the old account
-- link is removed. Nothing is deployed yet, so no backfill is needed.
ALTER TABLE events ALTER COLUMN venue_profile_id SET NOT NULL;

-- V1 declared events.venue_id inline (NOT NULL REFERENCES users(id)), so PostgreSQL named the
-- foreign key with the default convention: events_venue_id_fkey. An inline REFERENCES does not
-- create an index, and no migration added one, so only the constraint and the column go.
ALTER TABLE events DROP CONSTRAINT events_venue_id_fkey;

ALTER TABLE events DROP COLUMN venue_id;
