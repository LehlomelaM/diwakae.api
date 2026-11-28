package co.za.diwakae.common.exception;

import org.junit.jupiter.api.Test;
import org.springframework.core.MethodParameter;
import org.springframework.validation.BeanPropertyBindingResult;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

class ValidationErrorFormatterTest {

    private final ValidationErrorFormatter formatter = new ValidationErrorFormatter();

    @Test
    void format_rendersEachFieldAsFieldThenMessageJoinedWithSemicolon() {
        BeanPropertyBindingResult bindingResult = new BeanPropertyBindingResult(new Object(), "payload");
        bindingResult.addError(new FieldError("payload", "name", "must not be blank"));
        bindingResult.addError(new FieldError("payload", "email", "must be a well-formed email address"));
        MethodArgumentNotValidException exception =
                new MethodArgumentNotValidException(mock(MethodParameter.class), bindingResult);

        assertThat(formatter.format(exception))
                .isEqualTo("name: must not be blank; email: must be a well-formed email address");
    }

    @Test
    void format_returnsAnEmptyMessageWhenNoFieldFailed() {
        BeanPropertyBindingResult bindingResult = new BeanPropertyBindingResult(new Object(), "payload");
        MethodArgumentNotValidException exception =
                new MethodArgumentNotValidException(mock(MethodParameter.class), bindingResult);

        assertThat(formatter.format(exception)).isEmpty();
    }
}
