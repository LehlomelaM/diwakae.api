package co.za.diwakae.contact;

import co.za.diwakae.contact.dto.ContactRequest;
import co.za.diwakae.contact.dto.ContactResponse;
import co.za.diwakae.mail.MailService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

@ExtendWith(MockitoExtension.class)
class ContactServiceTest {

    private static final String CLIENT_IP = "203.0.113.7";

    @Mock
    private ContactMessageRepository contactMessageRepository;

    @Mock
    private MailService mailService;

    @Mock
    private ContactRateLimiter rateLimiter;

    private ContactService contactService;

    @BeforeEach
    void setUp() {
        contactService = new ContactService(contactMessageRepository, mailService, rateLimiter);
        given(rateLimiter.tryAcquire(CLIENT_IP)).willReturn(true);
    }

    private static ContactRequest request(String category) {
        return new ContactRequest(
                category,
                "Nomsa Mokoena",
                "nomsa@example.com",
                "I would like to ask about listing a venue.");
    }

    @Test
    void submit_persistsANewMessageAndReturnsTheAcknowledgement() {
        given(contactMessageRepository.save(any(ContactMessage.class)))
                .willAnswer(invocation -> invocation.getArgument(0));

        ContactResponse response = contactService.submit(request("QUERY"), CLIENT_IP);

        ArgumentCaptor<ContactMessage> captor = ArgumentCaptor.forClass(ContactMessage.class);
        verify(contactMessageRepository).save(captor.capture());
        ContactMessage stored = captor.getValue();

        assertThat(stored.getCategory()).isEqualTo(ContactCategory.QUERY);
        assertThat(stored.getName()).isEqualTo("Nomsa Mokoena");
        assertThat(stored.getEmail()).isEqualTo("nomsa@example.com");
        assertThat(stored.getMessage()).isEqualTo("I would like to ask about listing a venue.");
        assertThat(stored.getStatus()).isEqualTo(ContactStatus.NEW);
        assertThat(stored.getUserId()).isNull();
        assertThat(stored.getCreatedAt()).isNotNull();
        assertThat(response.message()).isEqualTo("Thank you. Your message has been received.");
    }

    @Test
    void submit_sendsTheStoredMessageToTheSiteInbox() {
        given(contactMessageRepository.save(any(ContactMessage.class)))
                .willAnswer(invocation -> invocation.getArgument(0));

        contactService.submit(request("VENUE_PARTNERSHIP"), CLIENT_IP);

        ArgumentCaptor<String> body = ArgumentCaptor.forClass(String.class);
        verify(mailService).sendSiteNotification(
                org.mockito.ArgumentMatchers.contains("VENUE_PARTNERSHIP"), body.capture());
        assertThat(body.getValue())
                .contains("Nomsa Mokoena")
                .contains("nomsa@example.com")
                .contains("I would like to ask about listing a venue.");
    }

    @Test
    void submit_stillSucceedsWhenTheNotificationThrows() {
        given(contactMessageRepository.save(any(ContactMessage.class)))
                .willAnswer(invocation -> invocation.getArgument(0));
        willThrow(new IllegalStateException("mail relay down"))
                .given(mailService).sendSiteNotification(anyString(), anyString());

        ContactResponse response = contactService.submit(request("COMPLAINT"), CLIENT_IP);

        assertThat(response.message()).isEqualTo("Thank you. Your message has been received.");
        verify(contactMessageRepository).save(any(ContactMessage.class));
    }

    @Test
    void submit_rejectsAnUnknownCategoryBeforePersisting() {
        assertThatThrownBy(() -> contactService.submit(request("NOT_A_CATEGORY"), CLIENT_IP))
                .isInstanceOfSatisfying(ResponseStatusException.class, ex ->
                        assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST))
                .hasMessageContaining("category");

        verify(contactMessageRepository, never()).save(any());
        verify(mailService, never()).sendSiteNotification(anyString(), anyString());
    }

    @Test
    void submit_rejectsARequestOverTheRateLimitBeforePersisting() {
        given(rateLimiter.tryAcquire(CLIENT_IP)).willReturn(false);

        assertThatThrownBy(() -> contactService.submit(request("QUERY"), CLIENT_IP))
                .isInstanceOfSatisfying(ResponseStatusException.class, ex ->
                        assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS));

        verify(contactMessageRepository, never()).save(any());
    }
}
