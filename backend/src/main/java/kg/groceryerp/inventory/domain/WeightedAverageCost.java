package kg.groceryerp.inventory.domain;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Средневзвешенная себестоимость (BR-001–BR-005, ALGORITHMS §2). Только расчёт оценки: какие партии уходят,
 * решает FEFO отдельно (CLAUDE.md, правило 3).
 */
public final class WeightedAverageCost {

    public static final int COST_SCALE = 4;
    public static final int MONEY_SCALE = 2;

    private WeightedAverageCost() {
    }

    /**
     * Приход {@code q} по себестоимости {@code c} при остатке {@code onHand} и средней {@code avgOld}:
     * {@code (Q × avg + q × c) / (Q + q)}, 4 знака HALF_UP; при пустом складе или без средней — {@code c} (BR-004).
     */
    public static BigDecimal afterReceipt(BigDecimal onHand, BigDecimal avgOld, BigDecimal q, BigDecimal c) {
        if (q.signum() <= 0) {
            throw new IllegalArgumentException("receipt quantity must be positive");
        }
        if (c.signum() < 0) {
            throw new IllegalArgumentException("unit cost must not be negative");
        }
        if (onHand.signum() == 0 || avgOld == null) {
            return c.setScale(COST_SCALE, RoundingMode.HALF_UP);
        }
        BigDecimal total = onHand.multiply(avgOld).add(q.multiply(c));
        return total.divide(onHand.add(q), COST_SCALE, RoundingMode.HALF_UP);
    }

    /** Стоимость количества по себестоимости единицы, 2 знака HALF_UP (BR-071). */
    public static BigDecimal amount(BigDecimal quantity, BigDecimal unitCost) {
        return quantity.abs().multiply(unitCost).setScale(MONEY_SCALE, RoundingMode.HALF_UP);
    }
}
