package kg.groceryerp.finance.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Формулы ALGORITHMS §9.1. Слагаемые — уже округлённые суммы строк документов; округление здесь только у
 * процентов и среднего чека (HALF_UP, 2 знака).
 */
public final class ProfitMath {

    private static final BigDecimal HUNDRED = new BigDecimal("100");

    private ProfitMath() {
    }

    /** Чистая выручка = выручка продаж − возвраты. */
    public static BigDecimal netRevenue(BigDecimal salesRevenue, BigDecimal returns) {
        return salesRevenue.subtract(returns);
    }

    /** Валовая прибыль = чистая выручка − себестоимость продаж (FR-152). */
    public static BigDecimal grossProfit(BigDecimal netRevenue, BigDecimal costOfSales) {
        return netRevenue.subtract(costOfSales);
    }

    /** Валовая маржа, % — не считается при чистой выручке 0. */
    public static BigDecimal marginPct(BigDecimal grossProfit, BigDecimal netRevenue) {
        if (netRevenue.signum() == 0) {
            return null;
        }
        return grossProfit.multiply(HUNDRED).divide(netRevenue, 2, RoundingMode.HALF_UP);
    }

    /** Операционная прибыль = валовая прибыль − потери − расходы (FR-153). */
    public static BigDecimal operatingProfit(BigDecimal grossProfit, BigDecimal losses, BigDecimal expenses) {
        return grossProfit.subtract(losses).subtract(expenses);
    }

    /** Средний чек = выручка продаж / число чеков; без чеков — {@code null}. */
    public static BigDecimal averageCheck(BigDecimal salesRevenue, long saleCount) {
        if (saleCount == 0) {
            return null;
        }
        return salesRevenue.divide(BigDecimal.valueOf(saleCount), 2, RoundingMode.HALF_UP);
    }
}
