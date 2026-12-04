package kg.groceryerp.returns.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;
import org.junit.jupiter.api.Test;

/** BR-091–BR-093: количество, сумма возврата и окно (AC-RET-01, 02, 05; ALGORITHMS §5.3, §9.2). */
class ReturnMathTest {

    private static BigDecimal d(String value) {
        return new BigDecimal(value);
    }

    @Test
    void AC_RET_01_moreThanSoldMinusReturnedIsRejectedWithAvailable() {
        assertThatThrownBy(() -> ReturnMath.requireReturnable(d("3.000"), d("3.000"), d("1.000"), "lines[0].quantity"))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.code()).isEqualTo(ErrorCode.RETURN_QTY_EXCEEDED);
                    assertThat(e.field()).isEqualTo("lines[0].quantity");
                    assertThat(e.params()).containsEntry("available", "2");
                });
        ReturnMath.requireReturnable(d("2.000"), d("3.000"), d("1.000"), "q");
    }

    @Test
    void weightedQuantityIsCheckedToThreeDecimals() {
        ReturnMath.requireReturnable(d("0.250"), d("1.250"), d("1.000"), "q");
        assertThatThrownBy(() -> ReturnMath.requireReturnable(d("0.251"), d("1.250"), d("1.000"), "q"))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.params()).containsEntry("available", "0.25"));
    }

    @Test
    void AC_RET_02_threeSingleReturnsOfHundredGive3333_3333_3334() {
        BigDecimal first = ReturnMath.share(d("100.00"), d("0.00"), d("3.000"), d("0.000"), d("1.000"));
        BigDecimal second = ReturnMath.share(d("100.00"), first, d("3.000"), d("1.000"), d("1.000"));
        BigDecimal third = ReturnMath.share(d("100.00"), first.add(second), d("3.000"), d("2.000"), d("1.000"));
        assertThat(first).isEqualByComparingTo("33.33");
        assertThat(second).isEqualByComparingTo("33.33");
        assertThat(third).isEqualByComparingTo("33.34");
        assertThat(first.add(second).add(third)).isEqualByComparingTo("100.00");
    }

    @Test
    void algorithmsExample_9_2_fiveOfFifteenGiveFourHundred() {
        assertThat(ReturnMath.share(d("1200.00"), d("0.00"), d("15.000"), d("0.000"), d("5.000")))
                .isEqualByComparingTo("400.00");
        assertThat(ReturnMath.share(d("862.50"), d("0.00"), d("15.000"), d("0.000"), d("5.000")))
                .isEqualByComparingTo("287.50");
    }

    @Test
    void wholeLineAtOnceReturnsTheLineTotal() {
        assertThat(ReturnMath.share(d("72.00"), d("0.00"), d("1.000"), d("0.000"), d("1.000")))
                .isEqualByComparingTo("72.00");
    }

    @Test
    void penniesNeverGoNegative() {
        // 10 шт на 0,05: частичные доли по 0,01 съели бы больше итога строки — доля не больше остатка
        BigDecimal returned = BigDecimal.ZERO;
        for (int i = 0; i < 9; i++) {
            BigDecimal part = ReturnMath.share(d("0.05"), returned, d("10.000"), d(i + ".000"), d("1.000"));
            assertThat(part.signum()).isGreaterThanOrEqualTo(0);
            returned = returned.add(part);
        }
        BigDecimal last = ReturnMath.share(d("0.05"), returned, d("10.000"), d("9.000"), d("1.000"));
        assertThat(last.signum()).isGreaterThanOrEqualTo(0);
        assertThat(returned.add(last)).isEqualByComparingTo("0.05");
    }

    @Test
    void AC_RET_05_windowOfFourteenDaysRejectsAFifteenDayOldReceipt() {
        LocalDate sold = LocalDate.of(2026, 11, 20);
        assertThat(ReturnMath.windowExpired(sold, 14, sold.plusDays(14))).isFalse();
        assertThat(ReturnMath.windowExpired(sold, 14, sold.plusDays(15))).isTrue();
        assertThat(ReturnMath.lastReturnDay(sold, 14)).isEqualTo(LocalDate.of(2026, 12, 4));
        // Окно 0 — только в день продажи
        assertThat(ReturnMath.windowExpired(sold, 0, sold)).isFalse();
        assertThat(ReturnMath.windowExpired(sold, 0, sold.plusDays(1))).isTrue();
    }
}
