package co.za.diwakae.event;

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
 * A venue-owned event image stored as up to three derived JPEG variants on local disk.
 *
 * <p>{@code objectKey} is the extension-less base key, for example
 * {@code events/42/8e5f...}; each variant is stored at {@code <objectKey>-<width>.jpg}. The
 * source image's dimensions after EXIF orientation is applied live on this row; variant dimensions
 * are deterministic from the target-width policy.</p>
 */
@Entity
@Table(
        name = "event_images",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_event_images_event_position",
                columnNames = {"event_id", "position"}),
        indexes = @Index(name = "idx_event_images_event_id", columnList = "event_id"),
        check = @CheckConstraint(name = "ck_event_images_position", constraint = "position BETWEEN 1 AND 3"))
public class EventImage {

    private static final short MAX_POSITION = 3;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "event_id", nullable = false)
    private Event event;

    @Column(name = "object_key", nullable = false, length = 255)
    private String objectKey;

    /**
     * Display position 1..3. Production stores this as {@code SMALLINT}, so it must be a
     * {@code short}, not an {@code Integer}, for Hibernate's schema validation to agree.
     */
    @Column(name = "position", nullable = false)
    private short position;

    @Column(name = "width", nullable = false)
    private int width;

    @Column(name = "height", nullable = false)
    private int height;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    /** Required by JPA. Application code creates images through {@link #builder()}. */
    protected EventImage() {
    }

    public static EventImageBuilder builder() {
        return new EventImageBuilder();
    }

    public Long getId() {
        return id;
    }

    public void setId(Long id) {
        this.id = id;
    }

    public Event getEvent() {
        return event;
    }

    public void setEvent(Event event) {
        this.event = Objects.requireNonNull(event, "event");
    }

    public String getObjectKey() {
        return objectKey;
    }

    public void setObjectKey(String objectKey) {
        if (objectKey == null || objectKey.isBlank()) {
            throw new IllegalArgumentException("objectKey must not be blank");
        }
        this.objectKey = objectKey;
    }

    public short getPosition() {
        return position;
    }

    public void setPosition(short position) {
        if (position < 1 || position > MAX_POSITION) {
            throw new IllegalArgumentException("position must be between 1 and " + MAX_POSITION);
        }
        this.position = position;
    }

    public int getWidth() {
        return width;
    }

    public void setWidth(int width) {
        if (width <= 0) {
            throw new IllegalArgumentException("width must be positive");
        }
        this.width = width;
    }

    public int getHeight() {
        return height;
    }

    public void setHeight(int height) {
        if (height <= 0) {
            throw new IllegalArgumentException("height must be positive");
        }
        this.height = height;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public void setCreatedAt(Instant createdAt) {
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt");
    }

    /** Builds a complete image row; creation-time invariants are checked here. */
    public static class EventImageBuilder {

        private Long id;
        private Event event;
        private String objectKey;
        private short position;
        private int width;
        private int height;
        private Instant createdAt;

        EventImageBuilder() {
        }

        public EventImageBuilder id(Long id) {
            this.id = id;
            return this;
        }

        public EventImageBuilder event(Event event) {
            this.event = event;
            return this;
        }

        public EventImageBuilder objectKey(String objectKey) {
            this.objectKey = objectKey;
            return this;
        }

        public EventImageBuilder position(short position) {
            this.position = position;
            return this;
        }

        public EventImageBuilder width(int width) {
            this.width = width;
            return this;
        }

        public EventImageBuilder height(int height) {
            this.height = height;
            return this;
        }

        public EventImageBuilder createdAt(Instant createdAt) {
            this.createdAt = createdAt;
            return this;
        }

        public EventImage build() {
            EventImage image = new EventImage();
            image.id = id;
            image.event = Objects.requireNonNull(event, "event");
            image.setObjectKey(objectKey);
            image.setPosition(position);
            image.setWidth(width);
            image.setHeight(height);
            image.createdAt = Objects.requireNonNull(createdAt, "createdAt");
            return image;
        }
    }
}
