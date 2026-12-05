package kg.groceryerp.replenishment.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import kg.groceryerp.replenishment.domain.ReplenishmentCalculator.BatchRisk;
import kg.groceryerp.replenishment.domain.ReplenishmentCalculator.Input;
import kg.groceryerp.replenishment.domain.ReplenishmentCalculator.Result;
import org.junit.jupiter.api.Test;

/** Примеры ALGORITHMS §11.2 и пограничные случаи §11.4. */
class ReplenishmentCalculatorTest {

    private static BigDecimal q(String value) {
        return new BigDecimal(value);
    }

    /** AC-REPL-01: D = 5, L = 2, R = 7, страховой запас 2 дня, кратность 12; партии X (8, 1 день) и Y (10, 20 дней). */
    private static Input acRepl01(BigDecimal expected, BigDecimal multiple, Integer shelfLife) {
        return new Input(q("5.0000"), 28, 2, 7, 2, q("18"), List.of(new BatchRisk(1, q("3")), new BatchRisk(20, q("0"))),
                expected, multiple, null, shelfLife, true);
    }

    @Test
    void AC_REPL_01_explainsEveryNumberAndRoundsUpToTheMultiple() {
        Result r = ReplenishmentCalculator.calculate(acRepl01(q("0"), q("12"), null));
        assertThat(r.safetyStock()).isEqualByComparingTo("10");
        assertThat(r.reorderPoint()).isEqualByComparingTo("20");
        assertThat(r.target()).isEqualByComparingTo("55");
        assertThat(r.expiringBeforeDelivery()).isEqualByComparingTo("3");
        assertThat(r.available()).isEqualByComparingTo("15");
        assertThat(r.expected()).isEqualByComparingTo("0");
        assertThat(r.need()).isEqualByComparingTo("40");
        assertThat(r.result()).isEqualByComparingTo("48");
        assertThat(r.recommended()).isTrue();
        assertThat(r.flags()).containsExactly(ReplenishmentFlag.URGENT);
    }

    @Test
    void AC_REPL_02_expectedDeliveryReducesTheNeed() {
        Result r = ReplenishmentCalculator.calculate(acRepl01(q("24"), q("12"), null));
        assertThat(r.need()).isEqualByComparingTo("16");
        assertThat(r.result()).isEqualByComparingTo("24");
    }

    @Test
    void AC_REPL_03_enoughStockGivesNoRecommendationAndLowStockIsUrgent() {
        Result none = ReplenishmentCalculator.calculate(new Input(q("5"), 28, 2, 7, 2, q("60"), List.of(), q("0"),
                null, null, null, true));
        assertThat(none.target()).isEqualByComparingTo("55");
        assertThat(none.recommended()).isFalse();
        assertThat(none.result()).isEqualByComparingTo("0");
        assertThat(none.flags()).isEmpty();

        Result urgent = ReplenishmentCalculator.calculate(new Input(q("5"), 28, 2, 7, 2, q("15"), List.of(), q("0"),
                null, null, null, true));
        assertThat(urgent.urgent()).isTrue();
        assertThat(urgent.result()).isEqualByComparingTo("40");
    }

    @Test
    void AC_REPL_04_shelfLifeCapsTheOrderAndRoundsDownToTheMultiple_D_039() {
        Result single = ReplenishmentCalculator.calculate(acRepl01(q("0"), q("1"), 5));
        assertThat(single.cap()).isEqualByComparingTo("25");
        assertThat(single.result()).isEqualByComparingTo("25");
        assertThat(single.flags()).containsExactly(ReplenishmentFlag.URGENT, ReplenishmentFlag.CAPPED_BY_SHELF_LIFE);

        Result dozen = ReplenishmentCalculator.calculate(acRepl01(q("0"), q("12"), 5));
        assertThat(dozen.result()).isEqualByComparingTo("24");
    }

    @Test
    void AC_REPL_05_partsOfTheExplanationAddUpToTheResult() {
        Result r = ReplenishmentCalculator.calculate(acRepl01(q("0"), q("12"), null));
        assertThat(r.target().subtract(r.available()).subtract(r.expected())).isEqualByComparingTo(r.need());
        assertThat(ReplenishmentCalculator.roundUp(r.need(), r.multiple())).isEqualByComparingTo(r.result());
        assertThat(r.stock().subtract(r.expiringBeforeDelivery())).isEqualByComparingTo(r.available());
    }

    @Test
    void AC_REPL_06_shortHistoryIsLowData() {
        Result r = ReplenishmentCalculator.calculate(new Input(q("5"), 10, 2, 7, 2, q("0"), List.of(), q("0"),
                null, null, null, true));
        assertThat(r.flags()).contains(ReplenishmentFlag.LOW_DATA);
    }

    @Test
    void fractionalDemandAndMinimumOrder() {
        Result r = ReplenishmentCalculator.calculate(new Input(q("3.2500"), 28, 3, 7, 2, q("14"),
                List.of(new BatchRisk(2, q("0")), new BatchRisk(30, q("0"))), q("0"), q("6"), q("24"), null, true));
        assertThat(r.safetyStock()).isEqualByComparingTo("6.5");
        assertThat(r.reorderPoint()).isEqualByComparingTo("16.25");
        assertThat(r.target()).isEqualByComparingTo("39");
        assertThat(r.available()).isEqualByComparingTo("14");
        assertThat(r.need()).isEqualByComparingTo("25");
        assertThat(r.result()).isEqualByComparingTo("30");
        assertThat(r.urgent()).isTrue();
    }

    @Test
    void minimumOrderRaisesASmallRecommendation() {
        Result r = ReplenishmentCalculator.calculate(new Input(q("1"), 28, 2, 7, 2, q("5"), List.of(), q("0"),
                null, q("24"), null, true));
        assertThat(r.need()).isEqualByComparingTo("6");
        assertThat(r.result()).isEqualByComparingTo("24");
    }

    @Test
    void capBelowMinimumOrderShowsTheCapWithAFlag() {
        Result r = ReplenishmentCalculator.calculate(new Input(q("1"), 28, 2, 7, 2, q("0"), List.of(), q("0"),
                q("6"), q("24"), 5, true));
        assertThat(r.cap()).isEqualByComparingTo("5");
        assertThat(r.result()).isEqualByComparingTo("0");
        assertThat(r.recommended()).isTrue();
        assertThat(r.flags()).contains(ReplenishmentFlag.CAPPED_BY_SHELF_LIFE,
                ReplenishmentFlag.MIN_ORDER_EXCEEDS_SHELF_LIFE);
    }

    @Test
    void noSalesGivesNoRecommendation() {
        Result r = ReplenishmentCalculator.calculate(new Input(q("0"), 28, 2, 7, 2, q("0"), List.of(), q("0"),
                null, null, null, true));
        assertThat(r.recommended()).isFalse();
        assertThat(r.flags()).isEmpty();
    }

    @Test
    void safetyDaysAreLimitedByHalfTheShelfLife() {
        Result r = ReplenishmentCalculator.calculate(new Input(q("2"), 28, 1, 2, 4, q("0"), List.of(), q("0"),
                null, null, 3, true));
        assertThat(r.safetyDays()).isEqualTo(1);
        assertThat(r.safetyStock()).isEqualByComparingTo("2");
    }

    @Test
    void weightGoodsUseGramStepWithoutMultiple() {
        Result r = ReplenishmentCalculator.calculate(new Input(q("1.2345"), 28, 2, 7, 2, q("3.5"), List.of(),
                q("0"), null, null, null, false));
        assertThat(r.multiple()).isEqualByComparingTo("0.001");
        // T = 1,2345 × 9 + 2,469 = 13,580 (3 знака), need = 13,580 − 3,500
        assertThat(r.need()).isEqualByComparingTo("10.080");
        assertThat(r.result()).isEqualByComparingTo("10.080");
    }

    @Test
    void piecesAreAlwaysWhole() {
        assertThat(ReplenishmentCalculator.multiple(q("2.5"), true)).isEqualByComparingTo("3");
        Result r = ReplenishmentCalculator.calculate(new Input(q("0.3333"), 28, 2, 7, 0, q("0"), List.of(), q("0"),
                null, null, null, true));
        assertThat(r.result().stripTrailingZeros().scale()).isLessThanOrEqualTo(0);
        assertThat(r.result()).isEqualByComparingTo("3");
    }
}
