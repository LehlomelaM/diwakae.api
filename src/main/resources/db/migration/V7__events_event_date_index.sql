-- MVP2: the default feed orders upcoming events by event_date; without this index that is a sort
-- (and eventually a sequential scan) on every request.
CREATE INDEX idx_events_event_date ON events (event_date);
