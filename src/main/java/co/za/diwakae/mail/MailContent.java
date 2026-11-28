package co.za.diwakae.mail;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Renders the verification message from the templates in {@code src/main/resources/mail}.
 *
 * <p>There is no template engine: the bodies are plain files and the only markup is placeholder
 * substitution applied with {@link String#replace(CharSequence, CharSequence)}. Three placeholders
 * are understood — {@code {{link}}}, {@code {{expiresAt}}} and {@code {{contact}}} — and anything
 * else is left untouched so a typo shows up in review instead of silently disappearing.</p>
 *
 * <p>Templates are read when a message is rendered, not at construction, so a missing file can never
 * stop the application context from starting; the send path logs it instead.</p>
 */
@Component
public class MailContent {

    static final String VERIFICATION_SUBJECT = "Confirm your email address for Diwakae";

    static final DateTimeFormatter EXPIRY_FORMAT =
            DateTimeFormatter.ofPattern("d MMMM yyyy 'at' HH:mm 'SAST'", Locale.ENGLISH)
                    .withZone(ZoneOffset.ofHours(2));

    private final Resource verificationText;
    private final Resource verificationHtml;

    public MailContent(@Value("classpath:mail/verification.txt") Resource verificationText,
                       @Value("classpath:mail/verification.html") Resource verificationHtml) {
        this.verificationText = Objects.requireNonNull(verificationText, "verificationText");
        this.verificationHtml = Objects.requireNonNull(verificationHtml, "verificationHtml");
    }

    /**
     * @throws UncheckedIOException if a template cannot be read; the caller logs it instead of
     *                              letting it reach the request thread
     */
    public VerificationMail verification(String link, Instant expiresAt, String contactAddress) {
        Objects.requireNonNull(link, "link");
        Objects.requireNonNull(expiresAt, "expiresAt");
        Objects.requireNonNull(contactAddress, "contactAddress");

        Map<String, String> values = Map.of(
                "{{link}}", link,
                "{{expiresAt}}", EXPIRY_FORMAT.format(expiresAt),
                "{{contact}}", contactAddress);
        return new VerificationMail(
                VERIFICATION_SUBJECT,
                render(verificationText, values),
                render(verificationHtml, values));
    }

    private static String render(Resource template, Map<String, String> values) {
        String rendered;
        try {
            rendered = template.getContentAsString(StandardCharsets.UTF_8);
        } catch (IOException ex) {
            throw new UncheckedIOException("Cannot read mail template " + template.getDescription(), ex);
        }
        for (Map.Entry<String, String> value : values.entrySet()) {
            rendered = rendered.replace(value.getKey(), value.getValue());
        }
        return rendered;
    }

    /** One rendered verification message: a subject plus a plain-text and an HTML body. */
    public record VerificationMail(String subject, String plainText, String html) {

        public VerificationMail {
            Objects.requireNonNull(subject, "subject");
            Objects.requireNonNull(plainText, "plainText");
            Objects.requireNonNull(html, "html");
        }
    }
}
