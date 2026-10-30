package co.za.diwakae.venue;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import org.hibernate.annotations.Fetch;
import org.hibernate.annotations.FetchMode;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * The public profile of one venue account. {@code userId} is the owning {@code users.id}; it is a
 * plain scalar rather than a {@code User} association so this feature never reaches into the user
 * feature's entity. Production keeps the foreign key; Hibernate only needs the column to validate.
 *
 * <p>The profile row is created by registration or the V5 backfill, never by a profile read.</p>
 */
@Entity
@Table(name = "venue_profiles")
public class VenueProfile {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "user_id", nullable = false, unique = true)
    private Long userId;

    @Column(name = "venue_name", nullable = false)
    private String venueName;

    @Column(name = "contact_person", nullable = false)
    private String contactPerson;

    @Column(name = "phone", nullable = false, length = 64)
    private String phone;

    @Column(name = "street_address", nullable = false)
    private String streetAddress;

    @Column(name = "suburb", nullable = false)
    private String suburb;

    @Column(name = "postal_code", nullable = false, length = 16)
    private String postalCode;

    @Enumerated(EnumType.STRING)
    @Column(name = "venue_type", nullable = false, length = 64)
    private VenueType venueType;

    @Column(columnDefinition = "TEXT")
    private String description;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    /**
     * Profile images ordered by display position. {@code SUBSELECT} keeps a batch of profiles from
     * turning into one image query per profile when the event feed asks for venue summaries.
     */
    @OneToMany(mappedBy = "venue", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("position ASC")
    @Fetch(FetchMode.SUBSELECT)
    private List<VenueImage> images = new ArrayList<>();

    protected VenueProfile() {
        // JPA
    }

    public VenueProfile(Long userId,
                        String venueName,
                        String contactPerson,
                        String phone,
                        String streetAddress,
                        String suburb,
                        String postalCode,
                        VenueType venueType,
                        String description,
                        Instant createdAt,
                        Instant updatedAt) {
        this.userId = Objects.requireNonNull(userId, "userId must not be null");
        this.venueName = Objects.requireNonNull(venueName, "venueName must not be null");
        this.contactPerson = Objects.requireNonNull(contactPerson, "contactPerson must not be null");
        this.phone = Objects.requireNonNull(phone, "phone must not be null");
        this.streetAddress = Objects.requireNonNull(streetAddress, "streetAddress must not be null");
        this.suburb = Objects.requireNonNull(suburb, "suburb must not be null");
        this.postalCode = Objects.requireNonNull(postalCode, "postalCode must not be null");
        this.venueType = Objects.requireNonNull(venueType, "venueType must not be null");
        this.description = description;
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt must not be null");
        this.updatedAt = Objects.requireNonNull(updatedAt, "updatedAt must not be null");
    }

    public Long getId() {
        return id;
    }

    public Long getUserId() {
        return userId;
    }

    public String getVenueName() {
        return venueName;
    }

    public String getContactPerson() {
        return contactPerson;
    }

    public String getPhone() {
        return phone;
    }

    public String getStreetAddress() {
        return streetAddress;
    }

    public String getSuburb() {
        return suburb;
    }

    public String getPostalCode() {
        return postalCode;
    }

    public VenueType getVenueType() {
        return venueType;
    }

    public String getDescription() {
        return description;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }

    public List<VenueImage> getImages() {
        return images;
    }

    public void setVenueName(String venueName) {
        this.venueName = Objects.requireNonNull(venueName, "venueName must not be null");
    }

    public void setContactPerson(String contactPerson) {
        this.contactPerson = Objects.requireNonNull(contactPerson, "contactPerson must not be null");
    }

    public void setPhone(String phone) {
        this.phone = Objects.requireNonNull(phone, "phone must not be null");
    }

    public void setStreetAddress(String streetAddress) {
        this.streetAddress = Objects.requireNonNull(streetAddress, "streetAddress must not be null");
    }

    public void setSuburb(String suburb) {
        this.suburb = Objects.requireNonNull(suburb, "suburb must not be null");
    }

    public void setPostalCode(String postalCode) {
        this.postalCode = Objects.requireNonNull(postalCode, "postalCode must not be null");
    }

    public void setVenueType(VenueType venueType) {
        this.venueType = Objects.requireNonNull(venueType, "venueType must not be null");
    }

    public void setDescription(String description) {
        this.description = description;
    }

    public void setUpdatedAt(Instant updatedAt) {
        this.updatedAt = Objects.requireNonNull(updatedAt, "updatedAt must not be null");
    }

    void setId(Long id) {
        this.id = id;
    }
}
