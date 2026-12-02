package kg.groceryerp.shared.money;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

/** S0-AC-08: себестоимость единицы — 4 знака; сумма себестоимости — 2 знака (BR-070, BR-071). */
class UnitCostTest {

    @Test
    void keepsFourDecimals() {
        assertThat(UnitCost.parse("57.5").toString()).isEqualTo("57.5000");
        // 100 / 3 = 33.3333 (HALF_UP)
        assertThat(UnitCost.of(new BigDecimal("33.33333")).toString()).isEqualTo("33.3333");
    }

    @Test
    void totalForQuantityRoundsToMoney() {
        assertThat(UnitCost.parse("57.5000").totalFor(Quantity.parse("3"))).isEqualTo(Money.parse("172.50"));
        // 33.3333 × 3 = 99.9999 → 100.00
        assertThat(UnitCost.parse("33.3333").totalFor(Quantity.parse("3"))).isEqualTo(Money.parse("100.00"));
    }
}
