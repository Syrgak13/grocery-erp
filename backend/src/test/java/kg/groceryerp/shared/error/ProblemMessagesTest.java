package kg.groceryerp.shared.error;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.Map;
import org.junit.jupiter.api.Test;

class ProblemMessagesTest {

    private final ProblemMessages messages = new ProblemMessages();

    @Test
    void everyErrorCodeHasRussianTitle() {
        for (ErrorCode code : ErrorCode.values()) {
            assertThat(messages.hasTitle(code)).as("title for %s", code).isTrue();
        }
    }

    @Test
    void namedParametersAreSubstituted() {
        assertThat(messages.message(ErrorCode.VALIDATION_QUANTITY_SCALE, Map.of("scale", 3)))
                .isEqualTo("Количество должно быть числом не более чем с 3 знаками после запятой.");
    }

    @Test
    void typeUriIsKebabCase() {
        assertThat(ErrorCode.VALIDATION_QUANTITY_SCALE.typeUri()).isEqualTo("/problems/validation-quantity-scale");
    }
}
