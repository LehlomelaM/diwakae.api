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
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.Instant;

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
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EventImage {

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
}
