package kg.groceryerp.inventory.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;
import org.junit.jupiter.api.Test;

/** Инвентаризация: AC-ADJ-01 (сумма), AC-ADJ-02, AC-ADJ-03 (себестоимость излишка). */
class StockCountRulesTest {

    private static ErrorCode code(Runnable action) {
        try {
            action.run();
        } catch (BusinessException e) {
            return e.code();
        }
        return null;
    }

    @Test
    void AC_ADJ_01_shortageOfTwoAtFortyIsEighty() {
        assertThat(WeightedAverageCost.amount(new BigDecimal("2"), new BigDecimal("40.0000"))).isEqualByComparingTo("80.00");
    }

    @Test
    void AC_ADJ_02_differenceNeedsReasonAndOtherNeedsComment() {
        assertThat(code(() -> StockCountRules.requireReason(new BigDecimal("-2"), null, null, "lines[0].", 1)))
                .isEqualTo(ErrorCode.REASON_REQUIRED);
        assertThat(code(() -> StockCountRules.requireReason(new BigDecimal("1"), AdjustmentReason.OTHER, " ", "", 1)))
                .isEqualTo(ErrorCode.COMMENT_REQUIRED);
        assertThat(code(() -> StockCountRules.requireReason(new BigDecimal("1"), AdjustmentReason.OTHER, "нашли", "", 1)))
                .isNull();
        assertThat(code(() -> StockCountRules.requireReason(new BigDecimal("-1"), AdjustmentReason.SHORTAGE, null, "", 1)))
                .isNull();
        // Без расхождения причина не нужна
        assertThat(code(() -> StockCountRules.requireReason(BigDecimal.ZERO, null, null, "", 1))).isNull();
    }

    @Test
    void AC_ADJ_03_surplusCostIsAverageOrOwnerPrice() {
        assertThat(StockCountRules.surplusUnitCost(new BigDecimal("40.0000"), new BigDecimal("99"), "", 1))
                .isEqualByComparingTo("40.0000");
        assertThat(StockCountRules.surplusUnitCost(null, new BigDecimal("12.5000"), "", 1)).isEqualByComparingTo("12.5");
        assertThat(code(() -> StockCountRules.surplusUnitCost(null, null, "lines[3].", 1))).isEqualTo(ErrorCode.COST_REQUIRED);
    }
}
