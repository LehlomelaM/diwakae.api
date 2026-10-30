package co.za.diwakae.contact;

import co.za.diwakae.contact.dto.ContactRequest;
import co.za.diwakae.contact.dto.ContactResponse;
import co.za.diwakae.mail.MailService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;

/**
 * Owns the contact-form rules: abuse limiting, category parsing, persistence and the optional
 * site-inbox notification. The controller only binds and delegates.
 *
 * <p>Notification failure is never allowed to fail the request: the row is already committed and
 * the visitor receives the same {@code 201}. {@link MailService} sends asynchronously and swallows
 * mail-relay failures itself, but a failure before hand-off is caught here as a final guard.</p>
 */
@Service
public class ContactService {

    private static final Logger log = LoggerFactory.getLogger(ContactService.class);

    private static final String ACKNOWLEDGEMENT =
            "Thank you. Your message has been received.";

    private final ContactMessageRepository contactMessageRepository;
    private final MailService mailService;
    private final ContactRateLimiter rateLimiter;

    public ContactService(ContactMessageRepository contactMessageRepository,
                          MailService mailService,
                          ContactRateLimiter rateLimiter) {
        this.contactMessageRepository = contactMessageRepository;
        this.mailService = mailService;
        this.rateLimiter = rateLimiter;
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

        notifySiteInbox(saved);

        return new ContactResponse(ACKNOWLEDGEMENT);
    }

    /**
     * Both throws below are temporary {@link ResponseStatusException}s until {@code diwakae-common}
     * owns contact-specific exception mappings. They still go through the shared error handler, so
     * the body is the standard {@code ErrorResponse}.
     */
    private void requireWithinRateLimit(String clientKey) {
        if (!rateLimiter.tryAcquire(clientKey)) {
            throw new ResponseStatusException(
                    HttpStatus.TOO_MANY_REQUESTS,
                    "Too many contact submissions; try again later");
        }
    }

    private static ContactCategory parseCategory(String value) {
        try {
            return ContactCategory.parse(value);
        } catch (IllegalArgumentException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, ex.getMessage(), ex);
        }
    }

    private void notifySiteInbox(ContactMessage message) {
        try {
            mailService.sendSiteNotification(
                    "New contact message: " + message.getCategory().name(),
                    notificationBody(message));
        } catch (RuntimeException ex) {
            // The submission is already stored. A notification is a convenience, not a condition
            // of success, so a mail failure must not turn the visitor's 201 into a 500.
            log.error("Contact message {} was stored but the site notification failed",
                    message.getId(), ex);
        }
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
