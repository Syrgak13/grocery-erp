package kg.groceryerp.expiration.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.util.List;
import kg.groceryerp.expiration.domain.SavedEstimate.DaySale;
import org.junit.jupiter.api.Test;

class SavedEstimateTest {

    @Test
    void AC_RISK_07_fourAtRiskFourSoldAfterMarkdown() {
        var saved = SavedEstimate.of(new BigDecimal("4"), List.of(new DaySale(new BigDecimal("4"), new BigDecimal("160.00"))));
        assertThat(saved.counted()).isEqualByComparingTo("4");
        assertThat(saved.amount()).isEqualByComparingTo("160.00");
    }

    @Test
    void neverCountsMoreThanTheRiskAtTheEvent() {
        var saved = SavedEstimate.of(new BigDecimal("3"), List.of(
                new DaySale(new BigDecimal("2"), new BigDecimal("80.00")),
                new DaySale(new BigDecimal("4"), new BigDecimal("168.00"))));
        assertThat(saved.soldAfter()).isEqualByComparingTo("6");
        assertThat(saved.counted()).isEqualByComparingTo("3");
        // 80,00 за первые 2 и 42,00 за одну из 4 по 42,00
        assertThat(saved.amount()).isEqualByComparingTo("122.00");
    }

    @Test
    void nothingSoldSavesNothing() {
        var saved = SavedEstimate.of(new BigDecimal("3"), List.of());
        assertThat(saved.amount()).isEqualByComparingTo("0.00");
    }
}
