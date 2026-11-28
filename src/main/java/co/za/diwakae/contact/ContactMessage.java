package co.za.diwakae.contact;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.Objects;

/**
 * One stored contact-form submission.
 *
 * <p>{@code userId} is a plain nullable scalar rather than a {@code User} association, so this
 * feature never reaches into the user feature's entity. The public endpoint has no caller identity
 * and stores {@code null}; the column and its foreign key exist for a future signed-in form.</p>
 *
 * <p>The entity carries the invariant that every stored message starts {@link ContactStatus#NEW}
 * and that its required text is present. It knows nothing about mail or HTTP.</p>
 */
@Entity
@Table(name = "contact_messages")
public class ContactMessage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Enumerated(EnumType.STRING)
    @Column(name = "category", nullable = false, length = 32)
    private ContactCategory category;

    @Column(name = "name", nullable = false)
    private String name;

    @Column(name = "email", nullable = false)
    private String email;

    @Column(name = "message", nullable = false, columnDefinition = "TEXT")
    private String message;

    @Column(name = "user_id")
    private Long userId;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 16)
    private ContactStatus status;

    protected ContactMessage() {
        // JPA
    }

    private ContactMessage(ContactCategory category,
                           String name,
                           String email,
                           String message,
                           Long userId,
                           Instant createdAt) {
        this.category = Objects.requireNonNull(category, "category must not be null");
        this.name = requireText(name, "name");
        this.email = requireText(email, "email");
        this.message = requireText(message, "message");
        this.userId = userId;
        this.createdAt = Objects.requireNonNull(createdAt, "createdAt must not be null");
        this.status = ContactStatus.NEW;
    }

    /**
     * Creates a submission in its initial {@link ContactStatus#NEW} state. Input is already
     * validated at the HTTP boundary; this factory only guards the entity's own invariants.
     */
    public static ContactMessage newMessage(ContactCategory category,
                                            String name,
                                            String email,
                                            String message,
                                            Long userId,
                                            Instant createdAt) {
        return new ContactMessage(category, name, email, message, userId, createdAt);
    }

    public Long getId() {
        return id;
    }

    public ContactCategory getCategory() {
        return category;
    }

    public String getName() {
        return name;
    }

    public String getEmail() {
        return email;
    }

    public String getMessage() {
        return message;
    }

    public Long getUserId() {
        return userId;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public ContactStatus getStatus() {
        return status;
    }

    private static String requireText(String value, String field) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(field + " must not be blank");
        }
        return value;
    }
}
