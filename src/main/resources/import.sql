-- Dev-only seed data. Hibernate executes this only when it creates the schema
-- from scratch (ddl-auto=create or create-drop), which happens in the dev profile.
-- Production uses ddl-auto=validate, so this never runs there.
-- NOTE: Hibernate's default import extractor reads one statement per line,
-- so every statement must be on a single line.

INSERT INTO users (email, name, password_hash, role, created_at) VALUES ('venue@example.com', 'Example Venue', '$2a$10$m7.nOjfVjTM.w95QiI2A8evOo7B.Cw0AX.x9daugrpcADS7G.000q', 'VENUE', TIMESTAMP WITH TIME ZONE '2026-01-01 09:00:00+02:00');
INSERT INTO cities (name) VALUES ('Cape Town');
INSERT INTO cities (name) VALUES ('Durban');
INSERT INTO cities (name) VALUES ('Johannesburg');
INSERT INTO cities (name) VALUES ('Pretoria');
INSERT INTO genres (name) VALUES ('Amapiano');
INSERT INTO genres (name) VALUES ('Afro beats');
INSERT INTO genres (name) VALUES ('Kwaito');
INSERT INTO genres (name) VALUES ('House');
INSERT INTO genres (name) VALUES ('hip-hop');
INSERT INTO genres (name) VALUES ('jazz');
INSERT INTO events (venue_id, title, description, event_date, city_id) SELECT id, 'Live Jazz Night', 'An evening of live jazz.', TIMESTAMP WITH TIME ZONE '2026-10-01 19:00:00+02:00', (SELECT id FROM cities WHERE name = 'Cape Town') FROM users WHERE email = 'venue@example.com';
INSERT INTO events (venue_id, title, description, event_date, city_id) SELECT id, 'Acoustic Sessions', 'Stripped-back acoustic sets.', TIMESTAMP WITH TIME ZONE '2026-10-02 19:00:00+02:00', (SELECT id FROM cities WHERE name = 'Johannesburg') FROM users WHERE email = 'venue@example.com';
INSERT INTO events (venue_id, title, description, event_date, city_id) SELECT id, 'Deep House Rooftop', 'Rooftop house all night.', TIMESTAMP WITH TIME ZONE '2026-10-03 19:00:00+02:00', (SELECT id FROM cities WHERE name = 'Durban') FROM users WHERE email = 'venue@example.com';
INSERT INTO events (venue_id, title, description, event_date, city_id) SELECT id, 'Comedy Showcase', 'Stand-up from local comics.', TIMESTAMP WITH TIME ZONE '2026-10-04 19:00:00+02:00', (SELECT id FROM cities WHERE name = 'Cape Town') FROM users WHERE email = 'venue@example.com';
INSERT INTO events (venue_id, title, description, event_date, city_id) SELECT id, 'Indie Rock Evening', 'Three up-and-coming bands.', TIMESTAMP WITH TIME ZONE '2026-10-05 19:00:00+02:00', (SELECT id FROM cities WHERE name = 'Pretoria') FROM users WHERE email = 'venue@example.com';
INSERT INTO events (venue_id, title, description, event_date, city_id) SELECT id, 'Sunday Soul Brunch', 'Soul, jazz and brunch.', TIMESTAMP WITH TIME ZONE '2026-10-06 12:00:00+02:00', (SELECT id FROM cities WHERE name = 'Cape Town') FROM users WHERE email = 'venue@example.com';
INSERT INTO events (venue_id, title, description, event_date, city_id) SELECT id, 'Classical Ensemble', 'Chamber music performance.', TIMESTAMP WITH TIME ZONE '2026-10-07 19:00:00+02:00', (SELECT id FROM cities WHERE name = 'Cape Town') FROM users WHERE email = 'venue@example.com';
INSERT INTO events (venue_id, title, description, event_date, city_id) SELECT id, 'Vinyl & Wine', 'Record spinning and wine tasting.', TIMESTAMP WITH TIME ZONE '2026-10-08 19:00:00+02:00', (SELECT id FROM cities WHERE name = 'Johannesburg') FROM users WHERE email = 'venue@example.com';
INSERT INTO events (venue_id, title, description, event_date, city_id) SELECT id, 'Afrobeats Party', 'Afrobeats and amapiano.', TIMESTAMP WITH TIME ZONE '2026-10-09 19:00:00+02:00', (SELECT id FROM cities WHERE name = 'Durban') FROM users WHERE email = 'venue@example.com';
INSERT INTO events (venue_id, title, description, event_date, city_id) SELECT id, 'Open Mic Poetry', 'Spoken word open mic.', TIMESTAMP WITH TIME ZONE '2026-10-10 19:00:00+02:00', (SELECT id FROM cities WHERE name = 'Cape Town') FROM users WHERE email = 'venue@example.com';
INSERT INTO events (venue_id, title, description, event_date, city_id) SELECT id, 'Blues & Brews', 'Live blues and craft beer.', TIMESTAMP WITH TIME ZONE '2026-10-11 19:00:00+02:00', (SELECT id FROM cities WHERE name = 'Cape Town') FROM users WHERE email = 'venue@example.com';
INSERT INTO events (venue_id, title, description, event_date, city_id) SELECT id, 'Electronic Warehouse', 'Warehouse electronic showcase.', TIMESTAMP WITH TIME ZONE '2026-10-12 19:00:00+02:00', (SELECT id FROM cities WHERE name = 'Johannesburg') FROM users WHERE email = 'venue@example.com';
INSERT INTO events (venue_id, title, description, event_date, city_id) SELECT id, 'Kizomba Social', 'Kizomba and semba social.', TIMESTAMP WITH TIME ZONE '2026-10-13 19:00:00+02:00', (SELECT id FROM cities WHERE name = 'Cape Town') FROM users WHERE email = 'venue@example.com';
INSERT INTO events (venue_id, title, description, event_date, city_id) SELECT id, 'Gospel Choir', 'Community gospel choir.', TIMESTAMP WITH TIME ZONE '2026-10-14 19:00:00+02:00', (SELECT id FROM cities WHERE name = 'Cape Town') FROM users WHERE email = 'venue@example.com';
INSERT INTO events (venue_id, title, description, event_date, city_id) SELECT id, 'Reggae Sunset', 'Roots reggae at sunset.', TIMESTAMP WITH TIME ZONE '2026-10-15 19:00:00+02:00', (SELECT id FROM cities WHERE name = 'Durban') FROM users WHERE email = 'venue@example.com';
INSERT INTO events (venue_id, title, description, event_date, city_id) SELECT id, 'Hip Hop Cypher', 'Open hip hop cypher.', TIMESTAMP WITH TIME ZONE '2026-10-16 19:00:00+02:00', (SELECT id FROM cities WHERE name = 'Pretoria') FROM users WHERE email = 'venue@example.com';
INSERT INTO events (venue_id, title, description, event_date, city_id) SELECT id, 'Piano Recital', 'Solo piano recital.', TIMESTAMP WITH TIME ZONE '2026-10-17 19:00:00+02:00', (SELECT id FROM cities WHERE name = 'Cape Town') FROM users WHERE email = 'venue@example.com';
INSERT INTO events (venue_id, title, description, event_date, city_id) SELECT id, 'Pub Quiz Night', 'Trivia with prizes.', TIMESTAMP WITH TIME ZONE '2026-10-18 19:00:00+02:00', (SELECT id FROM cities WHERE name = 'Johannesburg') FROM users WHERE email = 'venue@example.com';
INSERT INTO events (venue_id, title, description, event_date, city_id) SELECT id, 'Tango Milonga', 'Argentine tango milonga.', TIMESTAMP WITH TIME ZONE '2026-10-19 19:00:00+02:00', (SELECT id FROM cities WHERE name = 'Cape Town') FROM users WHERE email = 'venue@example.com';
INSERT INTO events (venue_id, title, description, event_date, city_id) SELECT id, 'Traditional Dance', 'Traditional dance showcase.', TIMESTAMP WITH TIME ZONE '2026-10-20 19:00:00+02:00', (SELECT id FROM cities WHERE name = 'Cape Town') FROM users WHERE email = 'venue@example.com';
INSERT INTO events (venue_id, title, description, event_date, city_id) SELECT id, 'Smooth Jazz Cruise', 'Jazz on the harbour.', TIMESTAMP WITH TIME ZONE '2026-10-21 19:00:00+02:00', (SELECT id FROM cities WHERE name = 'Cape Town') FROM users WHERE email = 'venue@example.com';
INSERT INTO events (venue_id, title, description, event_date, city_id) SELECT id, 'Metal Night', 'Heavy metal showcase.', TIMESTAMP WITH TIME ZONE '2026-10-22 19:00:00+02:00', (SELECT id FROM cities WHERE name = 'Johannesburg') FROM users WHERE email = 'venue@example.com';
INSERT INTO events (venue_id, title, description, event_date, city_id) SELECT id, 'Folk Festival', 'Weekend folk festival.', TIMESTAMP WITH TIME ZONE '2026-10-23 19:00:00+02:00', (SELECT id FROM cities WHERE name = 'Cape Town') FROM users WHERE email = 'venue@example.com';
INSERT INTO events (venue_id, title, description, event_date, city_id) SELECT id, 'Amapiano Sessions', 'Amapiano all night.', TIMESTAMP WITH TIME ZONE '2026-10-24 19:00:00+02:00', (SELECT id FROM cities WHERE name = 'Cape Town') FROM users WHERE email = 'venue@example.com';
INSERT INTO events (venue_id, title, description, event_date, city_id) SELECT id, 'Opera Gala', 'Opera highlights gala.', TIMESTAMP WITH TIME ZONE '2026-10-25 19:00:00+02:00', (SELECT id FROM cities WHERE name = 'Cape Town') FROM users WHERE email = 'venue@example.com';
INSERT INTO events (venue_id, title, description, event_date, city_id) SELECT id, 'Country Music', 'Live country music.', TIMESTAMP WITH TIME ZONE '2026-10-26 19:00:00+02:00', (SELECT id FROM cities WHERE name = 'Pretoria') FROM users WHERE email = 'venue@example.com';
INSERT INTO events (venue_id, title, description, event_date, city_id) SELECT id, 'Salsa Night', 'Salsa lessons and social.', TIMESTAMP WITH TIME ZONE '2026-10-27 19:00:00+02:00', (SELECT id FROM cities WHERE name = 'Durban') FROM users WHERE email = 'venue@example.com';
INSERT INTO events (venue_id, title, description, event_date, city_id) SELECT id, 'Drum Circle', 'Community drum circle.', TIMESTAMP WITH TIME ZONE '2026-10-28 19:00:00+02:00', (SELECT id FROM cities WHERE name = 'Cape Town') FROM users WHERE email = 'venue@example.com';
INSERT INTO events (venue_id, title, description, event_date, city_id) SELECT id, 'Indie Pop Showcase', 'Indie pop lineup.', TIMESTAMP WITH TIME ZONE '2026-10-29 19:00:00+02:00', (SELECT id FROM cities WHERE name = 'Johannesburg') FROM users WHERE email = 'venue@example.com';
INSERT INTO events (venue_id, title, description, event_date, city_id) SELECT id, 'New Year''s Eve Gala', 'Countdown celebration.', TIMESTAMP WITH TIME ZONE '2026-10-30 19:00:00+02:00', (SELECT id FROM cities WHERE name = 'Cape Town') FROM users WHERE email = 'venue@example.com';
INSERT INTO event_genres (event_id, genre_id, position) SELECT e.id, g.id, 1 FROM events e, genres g WHERE e.title = 'Live Jazz Night' AND g.name = 'jazz';
INSERT INTO event_genres (event_id, genre_id, position) SELECT e.id, g.id, 1 FROM events e, genres g WHERE e.title = 'Acoustic Sessions' AND g.name = 'jazz';
INSERT INTO event_genres (event_id, genre_id, position) SELECT e.id, g.id, 1 FROM events e, genres g WHERE e.title = 'Deep House Rooftop' AND g.name = 'House';
INSERT INTO event_genres (event_id, genre_id, position) SELECT e.id, g.id, 1 FROM events e, genres g WHERE e.title = 'Sunday Soul Brunch' AND g.name = 'jazz';
INSERT INTO event_genres (event_id, genre_id, position) SELECT e.id, g.id, 1 FROM events e, genres g WHERE e.title = 'Vinyl & Wine' AND g.name = 'House';
INSERT INTO event_genres (event_id, genre_id, position) SELECT e.id, g.id, 1 FROM events e, genres g WHERE e.title = 'Afrobeats Party' AND g.name = 'Afro beats';
INSERT INTO event_genres (event_id, genre_id, position) SELECT e.id, g.id, 1 FROM events e, genres g WHERE e.title = 'Open Mic Poetry' AND g.name = 'hip-hop';
INSERT INTO event_genres (event_id, genre_id, position) SELECT e.id, g.id, 1 FROM events e, genres g WHERE e.title = 'Blues & Brews' AND g.name = 'jazz';
INSERT INTO event_genres (event_id, genre_id, position) SELECT e.id, g.id, 1 FROM events e, genres g WHERE e.title = 'Electronic Warehouse' AND g.name = 'House';
INSERT INTO event_genres (event_id, genre_id, position) SELECT e.id, g.id, 1 FROM events e, genres g WHERE e.title = 'Kizomba Social' AND g.name = 'Kwaito';
INSERT INTO event_genres (event_id, genre_id, position) SELECT e.id, g.id, 1 FROM events e, genres g WHERE e.title = 'Hip Hop Cypher' AND g.name = 'hip-hop';
INSERT INTO event_genres (event_id, genre_id, position) SELECT e.id, g.id, 1 FROM events e, genres g WHERE e.title = 'Piano Recital' AND g.name = 'jazz';
INSERT INTO event_genres (event_id, genre_id, position) SELECT e.id, g.id, 1 FROM events e, genres g WHERE e.title = 'Smooth Jazz Cruise' AND g.name = 'jazz';
INSERT INTO event_genres (event_id, genre_id, position) SELECT e.id, g.id, 1 FROM events e, genres g WHERE e.title = 'Amapiano Sessions' AND g.name = 'Amapiano';
INSERT INTO event_genres (event_id, genre_id, position) SELECT e.id, g.id, 1 FROM events e, genres g WHERE e.title = 'Drum Circle' AND g.name = 'Kwaito';
INSERT INTO event_genres (event_id, genre_id, position) SELECT e.id, g.id, 1 FROM events e, genres g WHERE e.title = 'New Year''s Eve Gala' AND g.name = 'Amapiano';
