package kg.groceryerp.expiration.api;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * Ожидаемая продажа партий до срока по FEFO (BR-162, ALGORITHMS §10.1). Одна и та же функция нужна оценке
 * риска и пополнению (BR-173, ARCHITECTURE §4.4), поэтому она в {@code api} модуля expiration.
 *
 * <p>{@code sold_i = min(q_i, max(0, D × sell_days_i − Σ sold_j, j < i))}: продажи, которые «съест» более ранняя
 * партия, не уменьшают риск поздней. Результат точный, без округления: округляет вызывающий.
 */
public final class ExpectedSalesProjection {

    private ExpectedSalesProjection() {
    }

    /** Годная партия в порядке FEFO; {@code sellDays} — дни, когда её ещё можно продавать, включая сегодня. */
    public record Batch(long batchId, int sellDays, BigDecimal quantity) {
    }

    /** {@code expectedSold} — сколько продастся до срока, {@code remaining} — что останется ({@code q − sold}). */
    public record Projected(long batchId, BigDecimal expectedSold, BigDecimal remaining) {
    }

    /**
     * @param dailyDemand среднесуточные продажи D ≥ 0
     * @param fefoOrdered партии одного товара по возрастанию срока
     */
    public static List<Projected> project(BigDecimal dailyDemand, List<Batch> fefoOrdered) {
        List<Projected> result = new ArrayList<>(fefoOrdered.size());
        BigDecimal soldBefore = BigDecimal.ZERO;
        for (Batch batch : fefoOrdered) {
            BigDecimal capacity = dailyDemand.multiply(BigDecimal.valueOf(Math.max(0, batch.sellDays())))
                    .subtract(soldBefore).max(BigDecimal.ZERO);
            BigDecimal sold = batch.quantity().min(capacity);
            soldBefore = soldBefore.add(sold);
            result.add(new Projected(batch.batchId(), sold, batch.quantity().subtract(sold)));
        }
        return result;
    }
}
