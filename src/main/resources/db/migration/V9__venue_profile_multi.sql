-- MVP2: one account may own several venues, and each venue page owns its events.
--
-- V5 declared venue_profiles.user_id as an inline UNIQUE, so PostgreSQL named the constraint
-- with the default convention schema.table_column_key: venue_profiles_user_id_key. Drop only the
-- uniqueness rule; the foreign key (venue_profiles_user_id_fkey, ON DELETE CASCADE) stays, so
-- deleting an account still removes all of its venues.
ALTER TABLE venue_profiles DROP CONSTRAINT venue_profiles_user_id_key;

-- Events move from the owning account (events.venue_id) to the venue page
-- (events.venue_profile_id). Nullable for this stage: the current event code still writes
-- events.venue_id, and V10 will make the new column NOT NULL when the code switches over.
ALTER TABLE events ADD COLUMN venue_profile_id BIGINT NULL REFERENCES venue_profiles(id);

CREATE INDEX idx_events_venue_profile_id ON events (venue_profile_id);

-- No backfill on purpose: nothing is deployed, there is no production data to preserve, and the
-- dev seed is recreated by import.sql.
