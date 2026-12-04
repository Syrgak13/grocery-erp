package kg.groceryerp.shared.time;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.LocalDate;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;
import org.junit.jupiter.api.Test;

class ReportPeriodTest {

    private static final LocalDate TODAY = LocalDate.of(2026, 11, 26);

    @Test
    void defaultsToCurrentMonthUpToToday() {
        assertThat(ReportPeriod.resolve(null, null, TODAY))
                .isEqualTo(new ReportPeriod(LocalDate.of(2026, 11, 1), TODAY));
        assertThat(ReportPeriod.resolve(LocalDate.of(2026, 10, 5), null, TODAY).to()).isEqualTo(TODAY);
        assertThat(ReportPeriod.resolve(null, LocalDate.of(2026, 10, 20), TODAY).from())
                .isEqualTo(LocalDate.of(2026, 10, 1));
    }

    @Test
    void upTo366DaysIsAllowed() {
        var period = ReportPeriod.resolve(LocalDate.of(2024, 1, 1), LocalDate.of(2024, 12, 31), TODAY);
        assertThat(period.days()).isEqualTo(366);
        assertThatThrownBy(() -> ReportPeriod.resolve(LocalDate.of(2025, 1, 1), LocalDate.of(2026, 1, 2), TODAY))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.REPORT_PERIOD_TOO_LONG));
    }

    @Test
    void fromAfterToIsRejected() {
        assertThatThrownBy(() -> ReportPeriod.resolve(LocalDate.of(2026, 11, 2), LocalDate.of(2026, 11, 1), TODAY))
                .isInstanceOfSatisfying(BusinessException.class,
                        e -> assertThat(e.code()).isEqualTo(ErrorCode.VALIDATION_RANGE));
    }
}
