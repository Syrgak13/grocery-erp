package kg.groceryerp.sales.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.List;
import kg.groceryerp.sales.domain.SaleMath.Actor;
import kg.groceryerp.sales.domain.SaleMath.Discount;
import kg.groceryerp.sales.domain.SaleMath.LineInput;
import kg.groceryerp.sales.domain.SaleMath.Part;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;
import org.junit.jupiter.api.Test;

class SaleMathTest {

    private static final Actor OWNER = new Actor(true, new BigDecimal("10"));
    private static final Actor STAFF = new Actor(false, new BigDecimal("10"));

    private static BigDecimal d(String value) {
        return new BigDecimal(value);
    }

    private static LineInput line(String price, String qty, Discount discount, String unitCost) {
        return new LineInput(d(price), d(qty), List.of(new Part(d(qty), d(price))), discount, d(unitCost));
    }

    private static ErrorCode code(Runnable action) {
        try {
            action.run();
        } catch (BusinessException e) {
            return e.code();
        }
        return null;
    }

    @Test
    void acDisc01_percentDiscountIsRoundedHalfUp() {
        var result = SaleMath.calculate(List.of(line("55.55", "2", new Discount(DiscountType.PERCENT, d("10")), "30")),
                null, OWNER);
        assertThat(result.lines().getFirst().gross()).isEqualByComparingTo("111.10");
        assertThat(result.lines().getFirst().lineDiscount()).isEqualByComparingTo("11.11");
        assertThat(result.total()).isEqualByComparingTo("99.99");
    }

    @Test
    void acDisc04_amountDiscountAboveLineIsRejected() {
        assertThat(code(() -> SaleMath.calculate(
                List.of(line("100", "1", new Discount(DiscountType.AMOUNT, d("120")), "50")), null, OWNER)))
                .isEqualTo(ErrorCode.DISCOUNT_EXCEEDS_AMOUNT);
    }

    @Test
    void acDisc05_receiptDiscountIsSplitAndSumsToTheCent() {
        var result = SaleMath.calculate(List.of(line("100", "1", null, "1"), line("200", "1", null, "1"),
                line("33.33", "1", null, "1")), d("5"), OWNER);
        assertThat(result.lines()).extracting(SaleMath.LineResult::receiptDiscount)
                .usingElementComparator(BigDecimal::compareTo)
                .containsExactly(d("5.00"), d("10.00"), d("1.67"));
        assertThat(result.discount()).isEqualByComparingTo("16.67");
        assertThat(result.total()).isEqualByComparingTo("316.66");
    }

    @Test
    void br082_roundingDifferenceGoesToTheLargestLine() {
        // 3 × 0,10 при 50 %: каждая часть 0,05; цель round(0,30 × 50 %) = 0,15 — сходится без поправки.
        // 3 × 0,03 при 50 %: части 0,02 ×3 = 0,06; цель round(0,045) = 0,05 → −0,01 к первой наибольшей.
        var result = SaleMath.calculate(List.of(line("0.03", "1", null, "0"), line("0.03", "1", null, "0"),
                line("0.03", "1", null, "0")), d("50"), OWNER);
        assertThat(result.lines()).extracting(SaleMath.LineResult::receiptDiscount)
                .usingElementComparator(BigDecimal::compareTo)
                .containsExactly(d("0.01"), d("0.02"), d("0.02"));
        assertThat(result.discount()).isEqualByComparingTo("0.05");
    }

    @Test
    void acDisc02_staffLimitAppliesToLineAndReceiptOwnerHasNone() {
        var fifteen = new Discount(DiscountType.PERCENT, d("15"));
        assertThat(code(() -> SaleMath.calculate(List.of(line("100", "1", fifteen, "50")), null, STAFF)))
                .isEqualTo(ErrorCode.DISCOUNT_LIMIT_EXCEEDED);
        assertThat(code(() -> SaleMath.calculate(List.of(line("100", "1", null, "50")), d("15"), STAFF)))
                .isEqualTo(ErrorCode.DISCOUNT_LIMIT_EXCEEDED);
        // ALGORITHMS §6.3: 8 % на строку + 5 % на чек = 12,6 % > 10 %
        assertThat(code(() -> SaleMath.calculate(
                List.of(line("100", "1", new Discount(DiscountType.PERCENT, d("8")), "50")), d("5"), STAFF)))
                .isEqualTo(ErrorCode.DISCOUNT_LIMIT_EXCEEDED);
        assertThat(SaleMath.calculate(List.of(line("100", "1", fifteen, "50")), null, OWNER).total())
                .isEqualByComparingTo("85.00");
        assertThat(SaleMath.calculate(List.of(line("100", "1", new Discount(DiscountType.PERCENT, d("10")), "50")),
                null, STAFF).total()).isEqualByComparingTo("90.00");
    }

    @Test
    void zeroTotalIsForbiddenForStaffOnly() {
        var all = new Discount(DiscountType.PERCENT, d("100"));
        assertThat(code(() -> SaleMath.calculate(List.of(line("10", "1", all, "5")), null,
                new Actor(false, d("100"))))).isEqualTo(ErrorCode.ZERO_TOTAL_NOT_ALLOWED);
        assertThat(SaleMath.calculate(List.of(line("10", "1", all, "5")), null, OWNER).total()).isEqualByComparingTo("0");
    }

    @Test
    void acDisc07_belowCostIsFlagged() {
        var result = SaleMath.calculate(List.of(line("50", "1", new Discount(DiscountType.AMOUNT, d("10")), "45.0000")),
                null, OWNER);
        assertThat(result.lines().getFirst().total()).isEqualByComparingTo("40.00");
        assertThat(result.lines().getFirst().belowCost()).isTrue();
    }

    @Test
    void acDisc06_markdownPartLowersGrossAndIsReported() {
        var line = new LineInput(d("50"), d("3"), List.of(new Part(d("2"), d("30")), new Part(d("1"), d("50"))), null,
                d("20"));
        var result = SaleMath.calculate(List.of(line), null, STAFF);
        assertThat(result.lines().getFirst().gross()).isEqualByComparingTo("110.00");
        assertThat(result.lines().getFirst().markdown()).isEqualByComparingTo("40.00");
    }

    @Test
    void acPos05_changeAndInsufficientCash() {
        assertThat(SaleMath.change(d("735.50"), d("1000.00"))).isEqualByComparingTo("264.50");
        assertThatThrownBy(() -> SaleMath.change(d("735.50"), d("700.00")))
                .isInstanceOfSatisfying(BusinessException.class, e -> assertThat(e.code()).isEqualTo(ErrorCode.CASH_INSUFFICIENT));
    }

    @Test
    void br074_totalAboveTenMillionIsRejected() {
        assertThat(code(() -> SaleMath.calculate(List.of(line("9999999", "2", null, "1")), null, OWNER)))
                .isEqualTo(ErrorCode.VALIDATION_RANGE);
    }
}
