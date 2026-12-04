package kg.groceryerp.purchases.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;
import org.junit.jupiter.api.Test;

/** Проверки при проведении приёмки: AC-PUR-03, AC-PUR-04, AC-PUR-11, D-057. */
class ReceiptChecksTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 12, 4);

    @Test
    void AC_PUR_03_expiryIsRequiredForTrackedProducts() {
        assertThatThrownBy(() -> ReceiptChecks.requireExpiryRule(true, null, "lines[0].expiryDate"))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.code()).isEqualTo(ErrorCode.EXPIRY_REQUIRED);
                    assertThat(e.field()).isEqualTo("lines[0].expiryDate");
                });
        assertThatThrownBy(() -> ReceiptChecks.requireExpiryRule(false, TODAY, "f"))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.EXPIRY_NOT_ALLOWED));
        assertThatCode(() -> ReceiptChecks.requireExpiryRule(false, null, "f")).doesNotThrowAnyException();
    }

    @Test
    void AC_PUR_03_expiredOnReceiptIsRejectedButTodayIsAccepted() {
        assertThatThrownBy(() -> ReceiptChecks.rejectExpired(TODAY.minusDays(1), TODAY, "f"))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.EXPIRED_ON_RECEIPT));
        assertThatCode(() -> ReceiptChecks.rejectExpired(TODAY, TODAY, "f")).doesNotThrowAnyException();
    }

    @Test
    void AC_PUR_04_thirtyDaysForTenDayDefaultIsSuspicious() {
        assertThat(ReceiptChecks.isSuspicious(TODAY.plusDays(30), 10, TODAY)).isTrue();
        assertThat(ReceiptChecks.isSuspicious(TODAY.plusDays(20), 10, TODAY)).isFalse();
        assertThat(ReceiptChecks.isSuspicious(TODAY.plusYears(3), null, TODAY)).isFalse();
        assertThat(ReceiptChecks.isSuspicious(TODAY.plusYears(3).plusDays(1), null, TODAY)).isTrue();
        assertThat(ReceiptChecks.isSuspicious(null, 10, TODAY)).isFalse();
    }

    @Test
    @SuppressWarnings("unchecked")
    void AC_PUR_11_zeroCostNeedsConfirmation() {
        assertThat(ReceiptChecks.isZeroCost(new BigDecimal("0.0000"))).isTrue();
        var warnings = List.of(new ReceiptChecks.Warning(2, ReceiptChecks.ZERO_COST),
                new ReceiptChecks.Warning(1, ReceiptChecks.EXPIRY_SUSPICIOUS));
        assertThatThrownBy(() -> ReceiptChecks.requireConfirmations(warnings, false, true))
                .isInstanceOfSatisfying(BusinessException.class, e -> {
                    assertThat(e.code()).isEqualTo(ErrorCode.CONFIRMATION_REQUIRED);
                    assertThat((List<Map<String, Object>>) e.params().get("warnings"))
                            .containsExactly(Map.of("line", 2, "code", "ZERO_COST"));
                });
        assertThatCode(() -> ReceiptChecks.requireConfirmations(warnings, true, true)).doesNotThrowAnyException();
    }
}
