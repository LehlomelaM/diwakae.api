package co.za.diwakae.venue;

import jakarta.persistence.CheckConstraint;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;

import java.time.Instant;
import java.util.Objects;

/**
 * One venue-profile image stored as derived JPEG variants on local disk.
 *
 * <p>{@code objectKey} is the extension-less base key {@code venues/{profileId}/{uuid}}; each
 * variant sits next to it as {@code <objectKey>-<width>.jpg}. {@code position} is 1..3 with no
 * gaps, enforced here and by the database check/unique constraints.</p>
 */
@Entity
@Table(
        name = "venue_images",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_venue_images_venue_position",
                columnNames = {"venue_id", "position"}),
        indexes = @Index(name = "idx_venue_images_venue_id", columnList = "venue_id"),
        check = @CheckConstraint(name = "ck_venue_images_position", constraint = "position BETWEEN 1 AND 3"))
public class VenueImage {

    static final short MIN_POSITION = 1;
    static final short MAX_POSITION = 3;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "venue_id", nullable = false)
    private VenueProfile venue;

    @Column(name = "object_key", nullable = false, length = 255)
    private String objectKey;

    /** Production stores SMALLINT, so this must be a short for schema validation to agree. */
    @Column(name = "position", nullable = false)
    private short position;

    @Column(name = "width", nullable = false)
    private int width;

    @Column(name = "height", nullable = false)
    private int height;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected VenueImage() {
        // JPA
    }

    private VenueImage(VenueProfile venue,
                       String objectKey,
                       short position,
                       int width,
                       int height,
                       Instant createdAt) {
        this.venue = Objects.requireNonNull(venue, "venue must not be null");
        this.objectKey = Objects.requireNonNull(objectKey, "objectKey must not be null");
        if (position < MIN_POSITION || position > MAX_POSITION) {
            throw new IllegalArgumentException("position must be between 1 and 3");
        }
        this.position = position;
        this.width = width;
        this.height = height;
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt must not be null");
    }

    public static VenueImage create(VenueProfile venue,
                                    String objectKey,
                                    short position,
                                    int width,
                                    int height,
                                    Instant createdAt) {
        return new VenueImage(venue, objectKey, position, width, height, createdAt);
    }

    public Long getId() {
        return id;
    }

    public VenueProfile getVenue() {
        return venue;
    }

    public String getObjectKey() {
        return objectKey;
    }

    public short getPosition() {
        return position;
    }

    /** Moves this image to another display position, preserving the entity's 1..3 invariant. */
    void setPosition(short position) {
        if (position < MIN_POSITION || position > MAX_POSITION) {
            throw new IllegalArgumentException("position must be between 1 and 3");
        }
        this.position = position;
    }

    public int getWidth() {
        return width;
    }

    public int getHeight() {
        return height;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    void setId(Long id) {
        this.id = id;
    }
}
