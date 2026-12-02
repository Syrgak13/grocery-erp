package kg.groceryerp.shared.money;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;

/** S0-AC-08: деньги — 2 знака, HALF_UP, в JSON строкой (BR-005, BR-070, NFR-022). */
class MoneyTest {

    private final JsonMapper json = JsonMapper.builder().build();

    @Test
    void calculationsRoundHalfUpToTwoDecimals() {
        assertThat(Money.of(new BigDecimal("10.005")).toString()).isEqualTo("10.01");
        assertThat(Money.of(new BigDecimal("10.004")).toString()).isEqualTo("10.00");
        assertThat(Money.of(new BigDecimal("-10.005")).toString()).isEqualTo("-10.01");
    }

    @Test
    void timesRoundsResult() {
        // 3 × 33.33 = 99.99; 0.333 кг × 120.00 = 39.96
        assertThat(Money.parse("33.33").times(new BigDecimal("3")).toString()).isEqualTo("99.99");
        assertThat(Money.parse("120.00").times(new BigDecimal("0.333")).toString()).isEqualTo("39.96");
    }

    @Test
    void plusMinusAndComparison() {
        Money a = Money.parse("100.50");
        Money b = Money.parse("0.75");
        assertThat(a.plus(b)).isEqualTo(Money.parse("101.25"));
        assertThat(b.minus(a).isNegative()).isTrue();
        assertThat(a.compareTo(b)).isPositive();
        assertThat(Money.parse("0").isZero()).isTrue();
    }

    @Test
    void equalityIgnoresInputScale() {
        assertThat(Money.parse("5")).isEqualTo(Money.parse("5.00"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"10.001", "abc", "", "1e3", "1,50"})
    void strictParseRejectsInvalidInput(String text) {
        assertThatThrownBy(() -> Money.parse(text))
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).code())
                .isEqualTo(ErrorCode.VALIDATION_AMOUNT);
    }

    @Test
    void serializedAsStringAndParsedFromString() {
        record Line(Money price) {
        }
        assertThat(json.writeValueAsString(new Line(Money.parse("1234.5")))).isEqualTo("{\"price\":\"1234.50\"}");
        assertThat(json.readValue("{\"price\":\"57.10\"}", Line.class).price()).isEqualTo(Money.parse("57.10"));
    }
}
