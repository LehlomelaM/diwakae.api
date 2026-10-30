package co.za.diwakae.mail;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import jakarta.mail.MessagingException;
import jakarta.mail.Session;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import jakarta.mail.internet.MimeMultipart;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.io.ClassPathResource;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;

import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Properties;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

@ExtendWith(MockitoExtension.class)
class MailServiceTest {

    private static final String FROM = "no-reply@lehlo.co.za";
    private static final String INBOX = "dev@lehlo.co.za";
    private static final String RECIPIENT = "venue@example.com";
    private static final String TOKEN = "tok_SECRET_never_logged";
    private static final String LINK = "https://diwakae.com/verify-email?token=" + TOKEN;
    private static final Instant EXPIRES_AT = Instant.parse("2026-10-31T12:00:00Z");

    @Mock
    private JavaMailSender mailSender;

    @Mock
    private ObjectProvider<JavaMailSender> mailSenderProvider;

    private ListAppender<ILoggingEvent> logAppender;
    private MailService mailService;

    @BeforeEach
    void setUp() {
        logAppender = new ListAppender<>();
        logAppender.start();
        ((Logger) LoggerFactory.getLogger(SmtpMailService.class)).addAppender(logAppender);

        MailContent mailContent = new MailContent(
                new ClassPathResource("mail/verification.txt"),
                new ClassPathResource("mail/verification.html"));
        // Runnable::run keeps the send on the calling thread, so these tests never need to wait.
        mailService = new SmtpMailService(mailSenderProvider, Runnable::run, FROM, INBOX, mailContent);
    }

    @AfterEach
    void tearDown() {
        ((Logger) LoggerFactory.getLogger(SmtpMailService.class)).detachAppender(logAppender);
        logAppender.stop();
    }

    @Test
    void sendVerificationEmail_setsSenderRecipientSubjectAndLink() throws MessagingException {
        given(mailSenderProvider.getIfAvailable()).willReturn(mailSender);
        MimeMessage message = emptyMessage();
        given(mailSender.createMimeMessage()).willReturn(message);

        mailService.sendVerificationEmail(RECIPIENT, LINK, EXPIRES_AT);

        verify(mailSender).send(message);
        assertThat(((InternetAddress) message.getFrom()[0]).getAddress()).isEqualTo(FROM);
        assertThat(message.getAllRecipients()).hasSize(1);
        assertThat(((InternetAddress) message.getAllRecipients()[0]).getAddress()).isEqualTo(RECIPIENT);
        assertThat(message.getSubject()).isEqualTo(MailContent.VERIFICATION_SUBJECT);

        String body = allTextParts(message);
        assertThat(body).contains(LINK);
        assertThat(body).contains("31 October 2026 at 14:00 SAST");
        assertThat(body).contains(INBOX);
        assertThat(body).contains("Please confirm your email address for Diwakae by opening this link");
        assertThat(body).contains("<h1");
    }

    @Test
    void sendVerificationEmail_doesNothingWhenNoSenderBeanExists() {
        given(mailSenderProvider.getIfAvailable()).willReturn(null);

        assertThatCode(() -> mailService.sendVerificationEmail(RECIPIENT, LINK, EXPIRES_AT))
                .doesNotThrowAnyException();
        assertThatCode(() -> mailService.sendVerificationEmail(RECIPIENT, LINK, EXPIRES_AT))
                .doesNotThrowAnyException();

        verifyNoInteractions(mailSender);
        assertThat(messagesMatching("Mail is disabled")).hasSize(1);
    }

    @Test
    void sendVerificationEmail_swallowsMailExceptionAndLogsPurposeAndDomain() {
        given(mailSenderProvider.getIfAvailable()).willReturn(mailSender);
        given(mailSender.createMimeMessage()).willReturn(emptyMessage());
        willThrow(new MailSendException("relay refused the connection"))
                .given(mailSender).send(any(MimeMessage.class));

        assertThatCode(() -> mailService.sendVerificationEmail(RECIPIENT, LINK, EXPIRES_AT))
                .doesNotThrowAnyException();

        String logged = logged();
        assertThat(logged).contains("Could not send verification email");
        assertThat(logged).contains("***@example.com");
    }

    @Test
    void sendVerificationEmail_neverLogsTheTokenTheLinkOrTheFullRecipient() {
        given(mailSenderProvider.getIfAvailable()).willReturn(mailSender);
        given(mailSender.createMimeMessage()).willReturn(emptyMessage());
        willThrow(new MailSendException("relay refused the connection"))
                .given(mailSender).send(any(MimeMessage.class));

        mailService.sendVerificationEmail(RECIPIENT, LINK, EXPIRES_AT);

        String logged = logged();
        assertThat(logged).doesNotContain(TOKEN);
        assertThat(logged).doesNotContain("token=");
        assertThat(logged).doesNotContain(RECIPIENT);
        assertThat(logged).doesNotContain(FROM);
    }

    @Test
    void sendSiteNotification_sendsPlainTextToTheSiteInbox() throws MessagingException {
        given(mailSenderProvider.getIfAvailable()).willReturn(mailSender);
        MimeMessage message = emptyMessage();
        given(mailSender.createMimeMessage()).willReturn(message);

        mailService.sendSiteNotification("New contact message", "Category: QUERY");

        verify(mailSender).send(message);
        assertThat(((InternetAddress) message.getAllRecipients()[0]).getAddress()).isEqualTo(INBOX);
        assertThat(message.getSubject()).isEqualTo("New contact message");
        assertThat(allTextParts(message)).contains("Category: QUERY");
    }

    private static MimeMessage emptyMessage() {
        return new MimeMessage(Session.getInstance(new Properties()));
    }

    private String logged() {
        return logAppender.list.stream()
                .map(ILoggingEvent::getFormattedMessage)
                .collect(Collectors.joining("\n"));
    }

    private List<ILoggingEvent> messagesMatching(String fragment) {
        return logAppender.list.stream()
                .filter(event -> event.getFormattedMessage().contains(fragment))
                .toList();
    }

    private static String allTextParts(MimeMessage message) throws MessagingException {
        StringBuilder text = new StringBuilder();
        try {
            collectText(message.getContent(), text);
        } catch (IOException ex) {
            throw new IllegalStateException("Could not read the body of the test message", ex);
        }
        return text.toString();
    }

    private static void collectText(Object content, StringBuilder text) throws MessagingException, IOException {
        if (content instanceof MimeMultipart multipart) {
            for (int part = 0; part < multipart.getCount(); part++) {
                collectText(multipart.getBodyPart(part).getContent(), text);
            }
        } else if (content instanceof String string) {
            text.append(string).append('\n');
        }
    }
}
