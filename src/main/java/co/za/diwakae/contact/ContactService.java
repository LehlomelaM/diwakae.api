package co.za.diwakae.contact;

import co.za.diwakae.common.exception.InvalidRequestException;
import co.za.diwakae.common.exception.RateLimitExceededException;
import co.za.diwakae.contact.dto.ContactRequest;
import co.za.diwakae.contact.dto.ContactResponse;
import co.za.diwakae.mail.MailService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.time.Instant;
import java.util.Objects;

/**
 * Owns the contact-form rules: abuse limiting, category parsing, persistence and the optional
 * site-inbox notification. The controller only binds and delegates.
 *
 * <p>The notification is handed to {@link MailService} only after the transaction commits, so the
 * inbox is never told about a row that was rolled back. Mail failures are logged by the mail
 * feature and reported through {@link co.za.diwakae.mail.DeliveryOutcome}; they never change the
 * visitor's {@code 201}.</p>
 */
@Service
public class ContactService {

    private static final String ACKNOWLEDGEMENT =
            "Thank you. Your message has been received.";

    private final ContactMessageRepository contactMessageRepository;
    private final MailService mailService;
    private final ContactRateLimiter rateLimiter;

    public ContactService(ContactMessageRepository contactMessageRepository,
                          MailService mailService,
                          ContactRateLimiter rateLimiter) {
        this.contactMessageRepository =
                Objects.requireNonNull(contactMessageRepository, "contactMessageRepository");
        this.mailService = Objects.requireNonNull(mailService, "mailService");
        this.rateLimiter = Objects.requireNonNull(rateLimiter, "rateLimiter");
    }

    /**
     * Stores one submission and sends a best-effort notification to the site inbox.
     *
     * @param request   validated request body
     * @param clientKey caller identity used by the abuse limiter (the client IP)
     */
    @Transactional
    public ContactResponse submit(ContactRequest request, String clientKey) {
        requireWithinRateLimit(clientKey);

        ContactMessage saved = contactMessageRepository.save(ContactMessage.newMessage(
                parseCategory(request.category()),
                request.name(),
                request.email(),
                request.message(),
                null,
                Instant.now()));

        notifyAfterCommit(saved);

        return new ContactResponse(ACKNOWLEDGEMENT);
    }

    /**
     * Both throws below are mapped by {@code GlobalExceptionHandler}, so the body is the standard
     * {@code ErrorResponse}: {@code 429} for the limiter, {@code 400} for a bad category.
     */
    private void requireWithinRateLimit(String clientKey) {
        if (!rateLimiter.tryAcquire(clientKey)) {
            throw new RateLimitExceededException(
                    "Too many contact submissions; try again later");
        }
    }

    private static ContactCategory parseCategory(String value) {
        try {
            return ContactCategory.parse(value);
        } catch (IllegalArgumentException ex) {
            throw new InvalidRequestException(
                    "category: must be one of " + ContactCategory.allowedValues(), ex);
        }
    }

    /**
     * Defers the hand-off until the row is committed. When there is no transaction synchronization
     * (for example a direct unit-test call) the notification is sent immediately.
     */
    private void notifyAfterCommit(ContactMessage message) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            notifySiteInbox(message);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(
                new TransactionSynchronization() {
                    @Override
                    public void afterCommit() {
                        notifySiteInbox(message);
                    }
                });
    }

    private void notifySiteInbox(ContactMessage message) {
        mailService.sendSiteNotification(
                "New contact message: " + message.getCategory().name(),
                notificationBody(message));
    }

    private static String notificationBody(ContactMessage message) {
        return """
                New contact message

                Category: %s
                Name: %s
                Email: %s
                Account id: %s
                Stored at: %s

                Message:
                %s
                """.formatted(
                message.getCategory().name(),
                message.getName(),
                message.getEmail(),
                message.getUserId() == null ? "not signed in" : message.getUserId(),
                message.getCreatedAt(),
                message.getMessage());
    }
}
