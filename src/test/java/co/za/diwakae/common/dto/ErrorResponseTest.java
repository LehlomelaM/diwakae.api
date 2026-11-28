package co.za.diwakae.common.dto;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

import java.lang.reflect.RecordComponent;
import java.time.Instant;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Guards the published error-body contract: the component names and their order are what clients
 * and the generated REST Docs snippets read.
 */
class ErrorResponseTest {

    @Test
    void recordComponents_keepTheDocumentedFieldNamesInOrder() {
        String[] names = Arrays.stream(ErrorResponse.class.getRecordComponents())
                .map(RecordComponent::getName)
                .toArray(String[]::new);

        assertThat(names).containsExactly("timestamp", "status", "error", "message");
    }

    @Test
    void constructor_keepsTheSuppliedValues() {
        Instant timestamp = Instant.parse("2026-10-31T08:15:30Z");

        ErrorResponse response = new ErrorResponse(timestamp, 404, "Not Found", "Widget not found");

        assertThat(response.timestamp()).isEqualTo(timestamp);
        assertThat(response.status()).isEqualTo(404);
        assertThat(response.error()).isEqualTo("Not Found");
        assertThat(response.message()).isEqualTo("Widget not found");
    }

    @Test
    void serialization_usesTheDocumentedFieldNames() throws Exception {
        ObjectMapper mapper = new ObjectMapper();
        ErrorResponse response = new ErrorResponse(
                Instant.parse("2026-10-31T08:15:30Z"), 404, "Not Found", "Widget not found");

        String json = mapper.writeValueAsString(response);

        assertThat(json).isEqualTo(
                "{\"timestamp\":\"2026-10-31T08:15:30Z\","
                        + "\"status\":404,\"error\":\"Not Found\",\"message\":\"Widget not found\"}");
    }

    @Test
    void constructor_rejectsNullTimestampInsteadOfSerializingANullField() {
        assertThatThrownBy(() -> new ErrorResponse(null, 404, "Not Found", "Widget not found"))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("timestamp");
    }

    @Test
    void constructor_rejectsNullErrorInsteadOfSerializingANullField() {
        assertThatThrownBy(() -> new ErrorResponse(Instant.now(), 404, null, "Widget not found"))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("error");
    }

    @Test
    void constructor_rejectsNullMessageInsteadOfSerializingANullField() {
        assertThatThrownBy(() -> new ErrorResponse(Instant.now(), 404, "Not Found", null))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("message");
    }
}
