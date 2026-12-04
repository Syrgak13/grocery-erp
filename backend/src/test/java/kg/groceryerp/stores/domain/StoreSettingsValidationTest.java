package kg.groceryerp.stores.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.util.Map;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;
import org.junit.jupiter.api.Test;

/** AC-STORE-08, D-017: пороги сроков годности строго возрастают. */
class StoreSettingsValidationTest {

    private static StoreSettingsValues thresholds(int t1, int t2, int t3) {
        return new StoreSettingsValues(false, t1, t2, t3, 28, new BigDecimal("10"), 14, 2, 7, 2, 14);
    }

    @Test
    void AC_STORE_08_nonIncreasingThresholdsAreRejected() {
        assertThatThrownBy(() -> thresholds(7, 3, 14).validate())
                .isInstanceOf(BusinessException.class)
                .extracting(e -> ((BusinessException) e).code(), e -> ((BusinessException) e).field())
                .containsExactly(ErrorCode.VALIDATION_THRESHOLD_ORDER, "expiryT2Days");
        assertThatThrownBy(() -> thresholds(3, 7, 7).validate())
                .extracting(e -> ((BusinessException) e).field()).isEqualTo("expiryT3Days");
    }

    @Test
    void increasingThresholdsAreAccepted() {
        assertThatCode(() -> thresholds(3, 7, 14).validate()).doesNotThrowAnyException();
        assertThatCode(() -> thresholds(1, 2, 60).validate()).doesNotThrowAnyException();
    }

    @Test
    void discountIsKeptWithTwoDecimals() {
        assertThat(thresholds(3, 7, 14).staffDiscountLimitPct().toPlainString()).isEqualTo("10.00");
    }

    @Test
    void auditDifferenceContainsOnlyChangedFields() {
        var before = thresholds(3, 7, 14);
        var after = thresholds(3, 7, 21);
        assertThat(StoreSettingsValues.difference(before, after, false)).isEqualTo(Map.of("expiryT3Days", 14));
        assertThat(StoreSettingsValues.difference(before, after, true)).isEqualTo(Map.of("expiryT3Days", 21));
    }
}
