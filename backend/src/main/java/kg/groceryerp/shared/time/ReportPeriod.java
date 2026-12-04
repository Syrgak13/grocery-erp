package kg.groceryerp.shared.time;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Map;
import kg.groceryerp.shared.error.BusinessException;
import kg.groceryerp.shared.error.ErrorCode;

/**
 * Период отчёта по дням продаж Asia/Bishkek, обе границы включительно (AC-REP-06). Без границ — текущий месяц
 * до сегодняшнего дня; {@code from > to} — {@code VALIDATION_RANGE}; длиннее 366 дней — {@code REPORT_PERIOD_TOO_LONG}.
 */
public record ReportPeriod(LocalDate from, LocalDate to) {

    public static final int MAX_DAYS = 366;

    public static ReportPeriod resolve(LocalDate from, LocalDate to, LocalDate today) {
        LocalDate end = to != null ? to : (from != null && from.isAfter(today) ? from : today);
        LocalDate start = from != null ? from : end.withDayOfMonth(1);
        if (start.isAfter(end)) {
            throw BusinessException.forField(ErrorCode.VALIDATION_RANGE, "from");
        }
        if (ChronoUnit.DAYS.between(start, end) + 1 > MAX_DAYS) {
            throw BusinessException.forField(ErrorCode.REPORT_PERIOD_TOO_LONG, "to", Map.of("max", MAX_DAYS));
        }
        return new ReportPeriod(start, end);
    }

    public long days() {
        return ChronoUnit.DAYS.between(from, to) + 1;
    }
}
