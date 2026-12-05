package kg.groceryerp.expiration.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * Среднесуточные продажи D (BR-161, ALGORITHMS §10.1): (продано − возвращено за последние полные дни окна) / N.
 * N — окно (28 дней), если первая приёмка была не позже начала окна; иначе число дней с первой приёмки
 * (минимум 1). N < 7 — пометка LOW_DATA. Возвратов больше продаж — D = 0.
 *
 * @param perDay    D, 4 знака
 * @param netSold   продано за вычетом возвратов (не меньше 0)
 * @param periodDays N
 */
public record DailyDemand(BigDecimal perDay, BigDecimal netSold, int periodDays, boolean lowData) {

    public static final int LOW_DATA_DAYS = 7;

    public static DailyDemand of(BigDecimal sold, BigDecimal returned, LocalDate firstReceipt, LocalDate today,
                                 int windowDays) {
        int days = windowDays;
        if (firstReceipt != null) {
            long since = ChronoUnit.DAYS.between(firstReceipt, today);
            days = since >= windowDays ? windowDays : (int) Math.max(1, since);
        }
        BigDecimal net = sold.subtract(returned).max(BigDecimal.ZERO);
        BigDecimal perDay = net.divide(BigDecimal.valueOf(days), 4, RoundingMode.HALF_UP);
        return new DailyDemand(perDay, net, days, days < LOW_DATA_DAYS);
    }

    public boolean noSales() {
        return perDay.signum() == 0;
    }
}
