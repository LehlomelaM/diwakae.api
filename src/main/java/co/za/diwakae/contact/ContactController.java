package co.za.diwakae.contact;

import co.za.diwakae.contact.dto.ContactRequest;
import co.za.diwakae.contact.dto.ContactResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The public contact form. It binds, validates and delegates; all rules live in
 * {@link ContactService}. No token is required; {@code SecurityConfig} permits this exact route.
 */
@RestController
@RequestMapping("/api/contact")
public class ContactController {

    private final ContactService contactService;

    public ContactController(ContactService contactService) {
        this.contactService = contactService;
    }

    @PostMapping
    public ResponseEntity<ContactResponse> submit(
            @Valid @RequestBody ContactRequest request,
            HttpServletRequest servletRequest) {
        ContactResponse response =
                contactService.submit(request, servletRequest.getRemoteAddr());
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }
}
