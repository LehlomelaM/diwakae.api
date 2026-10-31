package co.za.diwakae.mail;

import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.Objects;

/**
 * Builds the {@link MimeMessage} for one outgoing mail from already-rendered content.
 *
 * <p>This class owns the shape of the message — sender, recipient, subject and the two bodies.
 * It knows nothing about the relay call, the executor or the outcome policy; those belong to
 * {@link SmtpMailService}. The sender address is configuration, never a constant.</p>
 */
@Component
class MailMessageComposer {

    private final String from;

    MailMessageComposer(@Value("${app.mail.from}") String from) {
        this.from = requireAddress(from, "app.mail.from");
    }

    /**
     * Builds a multipart message with a plain-text body and an HTML alternative.
     *
     * @throws MessagingException if Jakarta Mail rejects any header or body part
     */
    MimeMessage verification(JavaMailSender sender, String recipient, MailContent.VerificationMail content)
            throws MessagingException {
        MimeMessageHelper helper = newMessage(sender, recipient);
        helper.setSubject(content.subject());
        helper.setText(content.plainText(), content.html());
        return helper.getMimeMessage();
    }

    /**
     * Builds a plain-text message.
     *
     * @throws MessagingException if Jakarta Mail rejects any header or body part
     */
    MimeMessage notification(JavaMailSender sender, String recipient, String subject, String body)
            throws MessagingException {
        MimeMessageHelper helper = newMessage(sender, recipient);
        helper.setSubject(subject);
        helper.setText(body);
        return helper.getMimeMessage();
    }

    private MimeMessageHelper newMessage(JavaMailSender sender, String recipient) throws MessagingException {
        MimeMessageHelper helper = new MimeMessageHelper(
                sender.createMimeMessage(), true, StandardCharsets.UTF_8.name());
        helper.setFrom(from);
        helper.setTo(recipient);
        return helper;
    }

    private static String requireAddress(String value, String property) {
        Objects.requireNonNull(value, property);
        if (value.isBlank()) {
            throw new IllegalStateException(property + " must be a non-blank mail address");
        }
        return value.trim();
    }
}
