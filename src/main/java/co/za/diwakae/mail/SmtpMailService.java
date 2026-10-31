package co.za.diwakae.mail;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.task.TaskExecutor;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.stereotype.Service;

import java.io.UncheckedIOException;
import java.time.Instant;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * {@link MailService} over Spring's {@link JavaMailSender} and Jakarta Mail.
 *
 * <p>Boot only creates a {@code JavaMailSender} when {@code spring.mail.host} is set, so the sender
 * is optional: dev has no host and therefore no sender, and that is a normal state, not an error.
 * The sender is looked up per call through an {@link ObjectProvider} rather than caught by
 * exception.</p>
 *
 * <p>The message is prepared on the calling thread, which is cheap and lets a broken template be
 * reported as {@link DeliveryOutcome#FAILED}; the relay call is then handed to Boot's
 * auto-configured {@code applicationTaskExecutor}, so the request thread never waits for SMTP.
 * A relay failure after hand-off is logged at warn with the purpose and the recipient's domain
 * only — never the link, the token or the relay credentials — and stops there. The cause is kept
 * on every failure log record so the stack trace is still available to whoever reads it.</p>
 *
 * <p>Message construction lives in {@link MailMessageComposer} and template rendering in
 * {@link MailContent}; this class only decides whether to send, hands off, and publishes the
 * outcome.</p>
 */
@Service
public class SmtpMailService implements MailService {

    private static final Logger log = LoggerFactory.getLogger(SmtpMailService.class);

    private final ObjectProvider<JavaMailSender> mailSenderProvider;
    private final TaskExecutor taskExecutor;
    private final MailContent mailContent;
    private final MailMessageComposer messageComposer;
    private final String inbox;
    private final AtomicBoolean mailDisabledLogged = new AtomicBoolean();

    public SmtpMailService(ObjectProvider<JavaMailSender> mailSenderProvider,
                           @Qualifier("applicationTaskExecutor") TaskExecutor taskExecutor,
                           MailContent mailContent,
                           MailMessageComposer messageComposer,
                           @Value("${app.mail.inbox:dev@lehlo.co.za}") String inbox) {
        this.mailSenderProvider = Objects.requireNonNull(mailSenderProvider, "mailSenderProvider");
        this.taskExecutor = Objects.requireNonNull(taskExecutor, "taskExecutor");
        this.mailContent = Objects.requireNonNull(mailContent, "mailContent");
        this.messageComposer = Objects.requireNonNull(messageComposer, "messageComposer");
        this.inbox = requireAddress(inbox, "app.mail.inbox");
    }

    @Override
    public DeliveryOutcome sendVerificationEmail(String recipient, String verificationLink, Instant expiresAt) {
        Objects.requireNonNull(recipient, "recipient");
        Objects.requireNonNull(verificationLink, "verificationLink");
        Objects.requireNonNull(expiresAt, "expiresAt");

        JavaMailSender sender = mailSenderProvider.getIfAvailable();
        if (sender == null) {
            logMailDisabledOnce();
            return DeliveryOutcome.SKIPPED;
        }
        return handOff(sender, Purpose.VERIFICATION_EMAIL, recipient,
                () -> messageComposer.verification(sender, recipient,
                        mailContent.verification(verificationLink, expiresAt, inbox)));
    }

    @Override
    public DeliveryOutcome sendSiteNotification(String subject, String body) {
        Objects.requireNonNull(subject, "subject");
        Objects.requireNonNull(body, "body");

        JavaMailSender sender = mailSenderProvider.getIfAvailable();
        if (sender == null) {
            logMailDisabledOnce();
            return DeliveryOutcome.SKIPPED;
        }
        return handOff(sender, Purpose.SITE_NOTIFICATION, inbox,
                () -> messageComposer.notification(sender, inbox, subject, body));
    }

    /**
     * Prepares the message, then queues the relay call. Both steps can fail synchronously, and
     * both are reported as {@link DeliveryOutcome#FAILED} instead of thrown.
     */
    private DeliveryOutcome handOff(JavaMailSender sender,
                                    Purpose purpose,
                                    String recipient,
                                    MessagePreparation preparation) {
        MimeMessage message;
        try {
            message = preparation.prepare();
        } catch (MessagingException | UncheckedIOException ex) {
            log.warn("Could not prepare {} for {}; delivery not attempted",
                    purpose.label(), maskedDomain(recipient), ex);
            return DeliveryOutcome.FAILED;
        }
        try {
            taskExecutor.execute(() -> send(sender, message, purpose, recipient));
        } catch (TaskRejectedException ex) {
            log.warn("Could not hand off {} for {} to the mail executor",
                    purpose.label(), maskedDomain(recipient), ex);
            return DeliveryOutcome.FAILED;
        }
        return DeliveryOutcome.HANDED_OFF;
    }

    /**
     * Runs on the mail executor. The recipient is reduced to its domain; the subject, body and
     * link are never logged.
     */
    private static void send(JavaMailSender sender, MimeMessage message, Purpose purpose, String recipient) {
        try {
            sender.send(message);
            log.debug("Sent {} to {}", purpose.label(), maskedDomain(recipient));
        } catch (MailException ex) {
            log.warn("Could not send {} to {}; not propagated to the caller",
                    purpose.label(), maskedDomain(recipient), ex);
        }
    }

    private void logMailDisabledOnce() {
        if (mailDisabledLogged.compareAndSet(false, true)) {
            log.info("Mail is disabled: no JavaMailSender bean (spring.mail.host is not set). "
                    + "Verification and notification emails will be skipped.");
        }
    }

    /** Logs {@code ***@example.com}, never the local part of the address. */
    private static String maskedDomain(String address) {
        int at = address.lastIndexOf('@');
        return at < 0 || at == address.length() - 1 ? "unknown recipient" : "***@" + address.substring(at + 1);
    }

    private static String requireAddress(String value, String property) {
        Objects.requireNonNull(value, property);
        if (value.isBlank()) {
            throw new IllegalStateException(property + " must be a non-blank mail address");
        }
        return value.trim();
    }

    /** A message that is built on the caller's thread and may fail before it is queued. */
    @FunctionalInterface
    private interface MessagePreparation {
        MimeMessage prepare() throws MessagingException;
    }

    /** Closed set of purposes, used only for logging. */
    private enum Purpose {
        VERIFICATION_EMAIL("verification email"),
        SITE_NOTIFICATION("site notification");

        private final String label;

        Purpose(String label) {
            this.label = label;
        }

        String label() {
            return label;
        }
    }
}
