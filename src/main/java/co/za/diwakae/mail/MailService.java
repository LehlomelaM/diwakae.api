package co.za.diwakae.mail;

import java.time.Instant;

/**
 * Outbound transactional email.
 *
 * <p>Callers depend on this interface, never on {@code JavaMailSender}, {@code MimeMessage} or
 * {@code MimeMessageHelper}. Every method hands the message off and returns: sending is
 * asynchronous, so a slow or unreachable relay can neither block nor fail the caller. A failed send
 * is logged and swallowed, never thrown. When mail is not configured (no {@code spring.mail.host},
 * e.g. dev) the methods are a logged no-op.</p>
 */
public interface MailService {

    /**
     * Sends the email-verification message: subject, a plain-text body, an inline-styled HTML
     * alternative and the link the user must open. Returns before the message is sent.
     *
     * @param recipient        the address the account was registered with
     * @param verificationLink an absolute, already URL-encoded link
     *                         ({@code {app.web.base-url}/verify-email?token=...})
     * @param expiresAt        when the link stops working; rendered in SAST
     */
    void sendVerificationEmail(String recipient, String verificationLink, Instant expiresAt);

    /**
     * Sends a plain-text notification to the site inbox (contact-form submissions). Returns before
     * the message is sent.
     *
     * @param subject short, human-readable subject line
     * @param body    plain-text body
     */
    void sendSiteNotification(String subject, String body);
}
