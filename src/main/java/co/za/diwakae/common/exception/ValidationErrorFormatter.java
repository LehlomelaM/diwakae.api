package co.za.diwakae.common.exception;

import org.springframework.stereotype.Component;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;

import java.util.stream.Collectors;

/**
 * Turns Bean Validation failures into the single client-facing message used by the error contract.
 *
 * <p>One job: render each field as {@code field: message} and join them. It does not choose a
 * status, log, or build a response, so the wording can change without touching exception mapping.</p>
 */
@Component
public class ValidationErrorFormatter {

    private static final String FIELD_SEPARATOR = "; ";
    private static final String FIELD_MESSAGE_SEPARATOR = ": ";

    public String format(MethodArgumentNotValidException exception) {
        return exception.getBindingResult().getFieldErrors().stream()
                .map(this::describe)
                .collect(Collectors.joining(FIELD_SEPARATOR));
    }

    private String describe(FieldError fieldError) {
        return fieldError.getField() + FIELD_MESSAGE_SEPARATOR + fieldError.getDefaultMessage();
    }
}
