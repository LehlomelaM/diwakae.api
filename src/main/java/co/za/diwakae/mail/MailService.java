package co.za.diwakae.mail;

import java.time.Instant;

/**
 * Outbound transactional email.
 *
 * <p>Callers depend on this interface, never on {@code JavaMailSender}, {@code MimeMessage} or
 * {@code MimeMessageHelper}. Every method prepares the message, hands it to the mail executor and
 * returns a {@link DeliveryOutcome} before the relay is contacted, so a slow or unreachable relay
 * can neither block nor fail the caller. Operational failures are caught and logged inside this
 * feature and reported through the returned value; no mail failure is ever thrown at a caller.</p>
 *
 * <p>{@link DeliveryOutcome#FAILED} means the message could not even be prepared or handed off.
 * A relay failure that happens after {@link DeliveryOutcome#HANDED_OFF} is logged by this feature
 * and cannot be reported to the caller, who has already moved on. When mail is not configured
 * (no {@code spring.mail.host}, e.g. dev) the methods return {@link DeliveryOutcome#SKIPPED}.</p>
 */
public interface MailService {

    /**
     * Prepares and hands off the email-verification message: subject, a plain-text body, an
     * inline-styled HTML alternative and the link the user must open.
     *
     * @param recipient        the address the account was registered with
     * @param verificationLink an absolute, already URL-encoded link
     *                         ({@code {app.web.base-url}/verify-email?token=...})
     * @param expiresAt        when the link stops working; rendered in SAST
     * @return whether the message was handed off, skipped because no relay is configured, or
     *         could not be prepared
     */
    DeliveryOutcome sendVerificationEmail(String recipient, String verificationLink, Instant expiresAt);

    /**
     * Prepares and hands off a plain-text notification to the site inbox (contact-form
     * submissions).
     *
     * @param subject short, human-readable subject line
     * @param body    plain-text body
     * @return whether the message was handed off, skipped because no relay is configured, or
     *         could not be prepared
     */
    DeliveryOutcome sendSiteNotification(String subject, String body);
}
