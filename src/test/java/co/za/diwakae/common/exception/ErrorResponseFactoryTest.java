package co.za.diwakae.common.exception;

import co.za.diwakae.common.dto.ErrorResponse;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class ErrorResponseFactoryTest {

    private static final Instant NOW = Instant.parse("2026-10-31T08:15:30Z");
    private static final Clock FIXED_CLOCK = Clock.fixed(NOW, ZoneOffset.UTC);

    private final ErrorResponseFactory factory = new ErrorResponseFactory(FIXED_CLOCK);

    @Test
    void create_buildsThePublishedErrorShapeFromTheStatusAndMessage() {
        ResponseEntity<ErrorResponse> response =
                factory.create(HttpStatus.CONFLICT, "Email already registered");

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(response.getBody()).isEqualTo(
                new ErrorResponse(NOW, 409, "Conflict", "Email already registered"));
    }

    @Test
    void create_usesTheInjectedClockForTheTimestamp() {
        ErrorResponse body = factory.create(HttpStatus.BAD_REQUEST, "Bad input").getBody();

        assertThat(body).isNotNull();
        assertThat(body.timestamp()).isEqualTo(NOW);
    }

    @Test
    void create_rejectsANullMessageInsteadOfSerializingANullField() {
        assertThatThrownBy(() -> factory.create(HttpStatus.BAD_REQUEST, null))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("message");
    }
}
