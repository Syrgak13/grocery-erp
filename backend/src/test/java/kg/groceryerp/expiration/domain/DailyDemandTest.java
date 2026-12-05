package kg.groceryerp.expiration.domain;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import org.junit.jupiter.api.Test;

class DailyDemandTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 26);

    @Test
    void fullWindowDividesByTwentyEight() {
        DailyDemand d = DailyDemand.of(new BigDecimal("60"), new BigDecimal("4"), TODAY.minusDays(90), TODAY, 28);
        assertThat(d.perDay()).isEqualByComparingTo("2.0000");
        assertThat(d.periodDays()).isEqualTo(28);
        assertThat(d.lowData()).isFalse();
    }

    @Test
    void AC_RISK_03_noSalesGivesZero() {
        DailyDemand d = DailyDemand.of(BigDecimal.ZERO, BigDecimal.ZERO, TODAY.minusDays(60), TODAY, 28);
        assertThat(d.perDay()).isZero();
        assertThat(d.noSales()).isTrue();
    }

    @Test
    void AC_RISK_04_fiveDaysOfHistoryIsLowData() {
        DailyDemand d = DailyDemand.of(new BigDecimal("12"), BigDecimal.ZERO, TODAY.minusDays(5), TODAY, 28);
        assertThat(d.periodDays()).isEqualTo(5);
        assertThat(d.perDay()).isEqualByComparingTo("2.4000");
        assertThat(d.lowData()).isTrue();
    }

    @Test
    void receivedTodayDividesByOne() {
        DailyDemand d = DailyDemand.of(BigDecimal.ZERO, BigDecimal.ZERO, TODAY, TODAY, 28);
        assertThat(d.periodDays()).isEqualTo(1);
    }

    @Test
    void moreReturnsThanSalesGiveZero() {
        DailyDemand d = DailyDemand.of(new BigDecimal("2"), new BigDecimal("5"), TODAY.minusDays(40), TODAY, 28);
        assertThat(d.perDay()).isZero();
        assertThat(d.netSold()).isZero();
    }
}
