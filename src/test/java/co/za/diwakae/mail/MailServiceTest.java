package co.za.diwakae.mail;

import ch.qos.logback.classic.Level;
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
import org.springframework.core.task.TaskExecutor;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.mail.MailSendException;
import org.springframework.mail.javamail.JavaMailSender;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.never;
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
    private static final String EXPIRY_TEXT = "31 October 2026 at 14:00 SAST";

    @Mock
    private JavaMailSender mailSender;

    @Mock
    private ObjectProvider<JavaMailSender> mailSenderProvider;

    private ListAppender<ILoggingEvent> logAppender;
    private MailContent mailContent;
    private MailMessageComposer messageComposer;
    private MailService mailService;

    @BeforeEach
    void setUp() {
        logAppender = new ListAppender<>();
        logAppender.start();
        ((Logger) LoggerFactory.getLogger(SmtpMailService.class)).addAppender(logAppender);

        mailContent = new MailContent(
                new ClassPathResource("mail/verification.txt"),
                new ClassPathResource("mail/verification.html"));
        messageComposer = new MailMessageComposer(FROM);
        // Runnable::run keeps the send on the calling thread, so these tests never need to wait.
        mailService = new SmtpMailService(
                mailSenderProvider, Runnable::run, mailContent, messageComposer, INBOX);
    }

    @AfterEach
    void tearDown() {
        ((Logger) LoggerFactory.getLogger(SmtpMailService.class)).detachAppender(logAppender);
        logAppender.stop();
    }

    @Test
    void sendVerificationEmail_returnsHandedOffAndRendersAllPlaceholders() throws MessagingException {
        given(mailSenderProvider.getIfAvailable()).willReturn(mailSender);
        MimeMessage message = emptyMessage();
        given(mailSender.createMimeMessage()).willReturn(message);

        DeliveryOutcome outcome = mailService.sendVerificationEmail(RECIPIENT, LINK, EXPIRES_AT);

        assertThat(outcome).isEqualTo(DeliveryOutcome.HANDED_OFF);
        verify(mailSender).send(message);
        assertThat(((InternetAddress) message.getFrom()[0]).getAddress()).isEqualTo(FROM);
        assertThat(message.getAllRecipients()).hasSize(1);
        assertThat(((InternetAddress) message.getAllRecipients()[0]).getAddress()).isEqualTo(RECIPIENT);
        assertThat(message.getSubject()).isEqualTo(MailContent.VERIFICATION_SUBJECT);

        String body = allTextParts(message);
        assertThat(body).contains(LINK);
        assertThat(body).contains(EXPIRY_TEXT);
        assertThat(body).contains(INBOX);
        assertThat(body).contains("Please confirm your email address for Diwakae by opening this link");
        assertThat(body).contains("<h1");
    }

    @Test
    void verificationTemplates_renderLinkExpiryAndContact() {
        MailContent.VerificationMail mail = mailContent.verification(LINK, EXPIRES_AT, INBOX);

        assertThat(mail.plainText())
                .contains(LINK)
                .contains(EXPIRY_TEXT)
                .contains(INBOX);
        assertThat(mail.html())
                .contains(LINK)
                .contains(EXPIRY_TEXT)
                .contains(INBOX);
    }

    @Test
    void sendVerificationEmail_returnsSkippedWhenNoSenderBeanExists() {
        given(mailSenderProvider.getIfAvailable()).willReturn(null);

        DeliveryOutcome first = mailService.sendVerificationEmail(RECIPIENT, LINK, EXPIRES_AT);
        DeliveryOutcome second = mailService.sendVerificationEmail(RECIPIENT, LINK, EXPIRES_AT);

        assertThat(first).isEqualTo(DeliveryOutcome.SKIPPED);
        assertThat(second).isEqualTo(DeliveryOutcome.SKIPPED);
        verifyNoInteractions(mailSender);
        assertThat(messagesMatching("Mail is disabled")).hasSize(1);
    }

    @Test
    void sendVerificationEmail_handsTheSendToTheTaskExecutorInsteadOfSendingInline() throws MessagingException {
        given(mailSenderProvider.getIfAvailable()).willReturn(mailSender);
        given(mailSender.createMimeMessage()).willReturn(emptyMessage());
        RecordingTaskExecutor executor = new RecordingTaskExecutor();
        MailService service = new SmtpMailService(
                mailSenderProvider, executor, mailContent, messageComposer, INBOX);

        DeliveryOutcome outcome = service.sendVerificationEmail(RECIPIENT, LINK, EXPIRES_AT);

        assertThat(outcome).isEqualTo(DeliveryOutcome.HANDED_OFF);
        assertThat(executor.pending()).hasSize(1);
        verify(mailSender, never()).send(any(MimeMessage.class));
    }

    @Test
    void sendVerificationEmail_reportsMailFailureWithoutThrowingAndKeepsTheCause() {
        given(mailSenderProvider.getIfAvailable()).willReturn(mailSender);
        given(mailSender.createMimeMessage()).willReturn(emptyMessage());
        willThrow(new MailSendException("relay refused the connection"))
                .given(mailSender).send(any(MimeMessage.class));

        DeliveryOutcome outcome = mailService.sendVerificationEmail(RECIPIENT, LINK, EXPIRES_AT);

        assertThat(outcome).isEqualTo(DeliveryOutcome.HANDED_OFF);
        ILoggingEvent failure = firstMessageMatching("Could not send verification email");
        assertThat(failure.getLevel()).isEqualTo(Level.WARN);
        assertThat(failure.getThrowableProxy()).isNotNull();
        assertThat(failure.getThrowableProxy().getClassName()).isEqualTo(MailSendException.class.getName());
        assertThat(failure.getThrowableProxy().getMessage()).isEqualTo("relay refused the connection");
    }

    @Test
    void sendVerificationEmail_returnsFailedAndLogsTheCauseWhenTheTemplateCannotBeRead() {
        MailService service = new SmtpMailService(
                mailSenderProvider,
                Runnable::run,
                new MailContent(
                        new ClassPathResource("mail/absent.txt"),
                        new ClassPathResource("mail/absent.html")),
                messageComposer,
                INBOX);
        given(mailSenderProvider.getIfAvailable()).willReturn(mailSender);

        DeliveryOutcome outcome = service.sendVerificationEmail(RECIPIENT, LINK, EXPIRES_AT);

        assertThat(outcome).isEqualTo(DeliveryOutcome.FAILED);
        ILoggingEvent failure = firstMessageMatching("Could not prepare verification email");
        assertThat(failure.getLevel()).isEqualTo(Level.WARN);
        assertThat(failure.getThrowableProxy()).isNotNull();
        assertThat(failure.getThrowableProxy().getClassName()).isEqualTo(UncheckedIOException.class.getName());
        verifyNoInteractions(mailSender);
    }

    @Test
    void sendVerificationEmail_returnsFailedAndLogsTheCauseWhenTheExecutorRejectsTheTask()
            throws MessagingException {
        given(mailSenderProvider.getIfAvailable()).willReturn(mailSender);
        given(mailSender.createMimeMessage()).willReturn(emptyMessage());
        TaskExecutor rejecting = task -> {
            throw new TaskRejectedException("executor closed");
        };
        MailService service = new SmtpMailService(
                mailSenderProvider, rejecting, mailContent, messageComposer, INBOX);

        DeliveryOutcome outcome = service.sendVerificationEmail(RECIPIENT, LINK, EXPIRES_AT);

        assertThat(outcome).isEqualTo(DeliveryOutcome.FAILED);
        ILoggingEvent failure = firstMessageMatching("Could not hand off verification email");
        assertThat(failure.getLevel()).isEqualTo(Level.WARN);
        assertThat(failure.getThrowableProxy().getClassName()).isEqualTo(TaskRejectedException.class.getName());
        verify(mailSender, never()).send(any(MimeMessage.class));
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
    void sendSiteNotification_returnsHandedOffAndSendsPlainTextToTheSiteInbox() throws MessagingException {
        given(mailSenderProvider.getIfAvailable()).willReturn(mailSender);
        MimeMessage message = emptyMessage();
        given(mailSender.createMimeMessage()).willReturn(message);

        DeliveryOutcome outcome = mailService.sendSiteNotification("New contact message", "Category: QUERY");

        assertThat(outcome).isEqualTo(DeliveryOutcome.HANDED_OFF);
        verify(mailSender).send(message);
        assertThat(((InternetAddress) message.getAllRecipients()[0]).getAddress()).isEqualTo(INBOX);
        assertThat(((InternetAddress) message.getFrom()[0]).getAddress()).isEqualTo(FROM);
        assertThat(message.getSubject()).isEqualTo("New contact message");
        assertThat(allTextParts(message)).contains("Category: QUERY");
    }

    @Test
    void sendSiteNotification_returnsSkippedWhenNoSenderBeanExists() {
        given(mailSenderProvider.getIfAvailable()).willReturn(null);

        DeliveryOutcome outcome = mailService.sendSiteNotification("New contact message", "Category: QUERY");

        assertThat(outcome).isEqualTo(DeliveryOutcome.SKIPPED);
        verifyNoInteractions(mailSender);
    }

    @Test
    void sendSiteNotification_reportsMailFailureWithoutThrowingAndLogsPurposeAndDomain() {
        given(mailSenderProvider.getIfAvailable()).willReturn(mailSender);
        given(mailSender.createMimeMessage()).willReturn(emptyMessage());
        willThrow(new MailSendException("relay refused the connection"))
                .given(mailSender).send(any(MimeMessage.class));

        DeliveryOutcome outcome = mailService.sendSiteNotification("New contact message", "Category: QUERY");

        assertThat(outcome).isEqualTo(DeliveryOutcome.HANDED_OFF);
        ILoggingEvent failure = firstMessageMatching("Could not send site notification");
        assertThat(failure.getLevel()).isEqualTo(Level.WARN);
        assertThat(failure.getFormattedMessage()).contains("***@lehlo.co.za");
        assertThat(failure.getThrowableProxy().getClassName()).isEqualTo(MailSendException.class.getName());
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

    private ILoggingEvent firstMessageMatching(String fragment) {
        return messagesMatching(fragment).stream()
                .findFirst()
                .orElseThrow(() -> new AssertionError("Nothing was logged containing: " + fragment));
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

    /** Records the tasks it is handed instead of running them, to prove the send is deferred. */
    private static final class RecordingTaskExecutor implements TaskExecutor {

        private final List<Runnable> tasks = new ArrayList<>();

        @Override
        public void execute(Runnable task) {
            tasks.add(task);
        }

        List<Runnable> pending() {
            return List.copyOf(tasks);
        }
    }
}
