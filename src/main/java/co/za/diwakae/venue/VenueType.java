package co.za.diwakae.venue;

/**
 * The closed set of venue categories shown on a public profile.
 *
 * <p>{@link #OTHER} is required by the V5 backfill, which gives every pre-existing venue account
 * {@code 'OTHER'} until the venue edits its profile. It must stay in this enum or production
 * {@code ddl-auto=validate} and profile reads would fail.</p>
 */
public enum VenueType {

    BAR,
    CLUB,
    LIVE_MUSIC_VENUE,
    RESTAURANT,
    THEATRE,
    CONFERENCE_CENTRE,
    COMMUNITY_HALL,
    OUTDOOR,
    OTHER
}
