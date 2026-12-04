package kg.groceryerp.inventory.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

/** Средневзвешенная себестоимость: ALGORITHMS §2.3–2.5, AC-PUR-02, BR-004, BR-193. */
class WeightedAverageCostTest {

    private static BigDecimal d(String value) {
        return new BigDecimal(value);
    }

    @Test
    void AC_PUR_02_thirtyAtSixtyOnTopOfTenAtFifty() {
        assertThat(WeightedAverageCost.afterReceipt(d("10"), d("50.0000"), d("30"), d("60.00")))
                .isEqualByComparingTo("57.5000").hasScaleOf(4);
    }

    @Test
    void ALG_2_3_pieceExample() {
        BigDecimal avg = WeightedAverageCost.afterReceipt(BigDecimal.ZERO, null, d("10"), d("50.00"));
        assertThat(avg).isEqualByComparingTo("50.0000");
        avg = WeightedAverageCost.afterReceipt(d("10"), avg, d("30"), d("60.00"));
        assertThat(avg).isEqualByComparingTo("57.5000");
        // Продажа 15 шт: себестоимость 862,50, средняя не меняется
        assertThat(WeightedAverageCost.amount(d("-15"), avg)).isEqualByComparingTo("862.50");
        avg = WeightedAverageCost.afterReceipt(d("30"), avg, d("20"), d("66.00"));
        assertThat(avg).isEqualByComparingTo("60.9000");
    }

    @Test
    void ALG_2_4_weightExample() {
        BigDecimal avg = WeightedAverageCost.afterReceipt(BigDecimal.ZERO, null, d("0.800"), d("450.00"));
        avg = WeightedAverageCost.afterReceipt(d("0.800"), avg, d("1.000"), d("470.00"));
        assertThat(avg).isEqualByComparingTo("461.1111");
        assertThat(WeightedAverageCost.amount(d("1.250"), avg)).isEqualByComparingTo("576.39");
        assertThat(WeightedAverageCost.amount(d("0.550"), avg)).isEqualByComparingTo("253.61");
    }

    @Test
    void ALG_2_5_zeroCostBonusEntersAverageAsZero() {
        assertThat(WeightedAverageCost.afterReceipt(d("20"), d("30.0000"), d("4"), BigDecimal.ZERO))
                .isEqualByComparingTo("25.0000");
    }

    @Test
    void BR_004_emptyStockTakesReceiptCostEvenWithOldAverage() {
        assertThat(WeightedAverageCost.afterReceipt(BigDecimal.ZERO, d("57.5000"), d("5"), d("70.00")))
                .isEqualByComparingTo("70.0000");
    }

    @Test
    void ALG_2_5_reversalIsIssuedAtCurrentAverage() {
        BigDecimal avg = WeightedAverageCost.afterReceipt(d("10"), d("50.0000"), d("10"), d("70.00"));
        assertThat(avg).isEqualByComparingTo("60.0000");
        assertThat(WeightedAverageCost.amount(d("10"), avg)).isEqualByComparingTo("600.00");
    }

    @Test
    void rejectsNonPositiveQuantityAndNegativeCost() {
        assertThatThrownBy(() -> WeightedAverageCost.afterReceipt(BigDecimal.ZERO, null, BigDecimal.ZERO, d("1")))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> WeightedAverageCost.afterReceipt(BigDecimal.ZERO, null, d("1"), d("-1")))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
