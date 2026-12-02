package kg.groceryerp.shared.money;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import kg.groceryerp.shared.error.BusinessException;
import org.junit.jupiter.api.Test;

/** S0-AC-08: количество — 3 знака (1 г / 1 мл, BR-061). */
class QuantityTest {

    @Test
    void keepsThreeDecimals() {
        assertThat(Quantity.parse("1.25").toString()).isEqualTo("1.250");
        assertThat(Quantity.parse("3").toString()).isEqualTo("3.000");
    }

    @Test
    void moreThanThreeDecimalsIsRejected() {
        assertThatThrownBy(() -> Quantity.parse("0.0005")).isInstanceOf(BusinessException.class);
    }

    @Test
    void trailingZerosBeyondScaleAreAccepted() {
        assertThat(Quantity.parse("2.50000")).isEqualTo(Quantity.parse("2.5"));
    }

    @Test
    void wholeNumberCheckForPieces() {
        assertThat(Quantity.parse("3.000").isWhole()).isTrue();
        assertThat(Quantity.parse("3.5").isWhole()).isFalse();
    }

    @Test
    void arithmetic() {
        Quantity stock = Quantity.parse("10.000");
        assertThat(stock.minus(Quantity.parse("0.250"))).isEqualTo(Quantity.parse("9.75"));
        assertThat(stock.plus(Quantity.parse("1"))).isEqualTo(Quantity.parse("11"));
        assertThat(Quantity.parse("0").minus(stock).isNegative()).isTrue();
        assertThat(Quantity.of(new BigDecimal("0.0005")).toString()).isEqualTo("0.001");
    }
}
