package co.za.diwakae.mail;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.task.TaskExecutor;
import org.springframework.mail.MailException;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Service;

import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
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
 * <p>Work is handed to Boot's auto-configured {@code applicationTaskExecutor}; the calling request
 * thread never waits for SMTP. Every failure that is a mail failure is logged at warn with the
 * purpose and the recipient's domain only — never the link, the token or the relay credentials.</p>
 */
@Service
public class SmtpMailService implements MailService {

    private static final Logger log = LoggerFactory.getLogger(SmtpMailService.class);

    private final ObjectProvider<JavaMailSender> mailSenderProvider;
    private final TaskExecutor taskExecutor;
    private final MailContent mailContent;
    private final String from;
    private final String inbox;
    private final AtomicBoolean mailDisabledLogged = new AtomicBoolean();

    public SmtpMailService(ObjectProvider<JavaMailSender> mailSenderProvider,
                           @Qualifier("applicationTaskExecutor") TaskExecutor taskExecutor,
                           @Value("${app.mail.from}") String from,
                           @Value("${app.mail.inbox:dev@lehlo.co.za}") String inbox,
                           MailContent mailContent) {
        this.mailSenderProvider = Objects.requireNonNull(mailSenderProvider, "mailSenderProvider");
        this.taskExecutor = Objects.requireNonNull(taskExecutor, "taskExecutor");
        this.mailContent = Objects.requireNonNull(mailContent, "mailContent");
        this.from = requireAddress(from, "app.mail.from");
        this.inbox = requireAddress(inbox, "app.mail.inbox");
    }

    @Override
    public void sendVerificationEmail(String recipient, String verificationLink, Instant expiresAt) {
        Objects.requireNonNull(recipient, "recipient");
        Objects.requireNonNull(verificationLink, "verificationLink");
        Objects.requireNonNull(expiresAt, "expiresAt");

        JavaMailSender sender = mailSenderProvider.getIfAvailable();
        if (sender == null) {
            logMailDisabledOnce();
            return;
        }
        taskExecutor.execute(() -> sendVerification(sender, recipient, verificationLink, expiresAt));
    }

    @Override
    public void sendSiteNotification(String subject, String body) {
        Objects.requireNonNull(subject, "subject");
        Objects.requireNonNull(body, "body");

        JavaMailSender sender = mailSenderProvider.getIfAvailable();
        if (sender == null) {
            logMailDisabledOnce();
            return;
        }
        taskExecutor.execute(() -> sendNotification(sender, subject, body));
    }

    private void sendVerification(JavaMailSender sender, String recipient, String link, Instant expiresAt) {
        try {
            MailContent.VerificationMail content = mailContent.verification(link, expiresAt, inbox);
            MimeMessageHelper helper = newMessage(sender, recipient, true);
            helper.setSubject(content.subject());
            helper.setText(content.plainText(), content.html());
            sender.send(helper.getMimeMessage());
            log.debug("Sent verification email to {}", maskedDomain(recipient));
        } catch (MailException | MessagingException | UncheckedIOException ex) {
            log.warn("Could not send verification email to {}: {}", maskedDomain(recipient), ex.getMessage());
        }
    }

    private void sendNotification(JavaMailSender sender, String subject, String body) {
        try {
            MimeMessageHelper helper = newMessage(sender, inbox, false);
            helper.setSubject(subject);
            helper.setText(body);
            sender.send(helper.getMimeMessage());
            log.debug("Sent site notification to {}", maskedDomain(inbox));
        } catch (MailException | MessagingException ex) {
            log.warn("Could not send site notification to {}: {}", maskedDomain(inbox), ex.getMessage());
        }
    }

    private MimeMessageHelper newMessage(JavaMailSender sender, String recipient, boolean multipart)
            throws MessagingException {
        MimeMessage message = sender.createMimeMessage();
        MimeMessageHelper helper = new MimeMessageHelper(message, multipart, StandardCharsets.UTF_8.name());
        helper.setFrom(from);
        helper.setTo(recipient);
        return helper;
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
        if (value == null || value.isBlank()) {
            throw new IllegalStateException(property + " must be a non-blank mail address");
        }
        return value.trim();
    }
}
